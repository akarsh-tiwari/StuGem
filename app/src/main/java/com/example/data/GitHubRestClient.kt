package com.example.data

import android.util.Base64
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.stugem.workspace.LocalGitEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class GitHubDeviceCodeResponse(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int
)

sealed class DevicePollResult {
    data class Success(val accessToken: String) : DevicePollResult()
    data object Pending : DevicePollResult()
    data class SlowDown(val newIntervalSeconds: Int) : DevicePollResult()
    data class Error(val message: String) : DevicePollResult()
}

data class GitHubUser(
    val login: String,
    val name: String?,
    val email: String?
)

data class GitHubArtifactLink(
    val id: Long,
    val name: String,
    val sizeBytes: Long,
    val htmlDownloadUrl: String
)

data class GitHubWorkflowRun(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String?,
    val htmlUrl: String,
    val updatedAt: String,
    val artifacts: List<GitHubArtifactLink> = emptyList(),
    val releaseDownloadUrl: String? = null
)

data class GitHubPushOutcome(
    val owner: String,
    val repo: String,
    val branch: String,
    val commitSha: String,
    val repoUrl: String,
    val createdNewRepo: Boolean
)

class TokenExpiredException(message: String) : IOException(message)

class GitHubRestClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val mapAdapter = moshi.adapter<Map<String, Any>>(mapType)
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun requestDeviceCode(clientId: String): Result<GitHubDeviceCodeResponse> = withContext(Dispatchers.IO) {
        runCatching {
            require(clientId.isNotBlank()) { "GitHub OAuth Client ID is required for Device Flow." }
            val body = FormBody.Builder()
                .add("client_id", clientId.trim())
                .add("scope", "repo workflow")
                .build()
            val req = Request.Builder()
                .url("https://github.com/login/device/code")
                .header("Accept", "application/json")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IOException("GitHub Device Flow error HTTP ${resp.code}: $text")
                val map = mapAdapter.fromJson(text) ?: throw IOException("Invalid GitHub response")
                val err = map["error_description"] as? String ?: map["error"] as? String
                if (!err.isNullOrBlank()) throw IOException(err)
                GitHubDeviceCodeResponse(
                    deviceCode = map["device_code"] as String,
                    userCode = map["user_code"] as String,
                    verificationUri = (map["verification_uri"] as? String) ?: CustomTabsLauncher.GITHUB_DEVICE_URL,
                    expiresInSeconds = (map["expires_in"] as? Number)?.toInt() ?: 900,
                    intervalSeconds = (map["interval"] as? Number)?.toInt() ?: 5
                )
            }
        }
    }

    suspend fun pollDeviceToken(clientId: String, deviceCode: String): DevicePollResult = withContext(Dispatchers.IO) {
        runCatching {
            val body = FormBody.Builder()
                .add("client_id", clientId.trim())
                .add("device_code", deviceCode)
                .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                .build()
            val req = Request.Builder()
                .url("https://github.com/login/oauth/access_token")
                .header("Accept", "application/json")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val map = mapAdapter.fromJson(text) ?: return@use DevicePollResult.Error("Malformed response")
                val token = map["access_token"] as? String
                if (!token.isNullOrBlank()) {
                    return@use DevicePollResult.Success(token)
                }
                when (map["error"] as? String) {
                    "authorization_pending" -> DevicePollResult.Pending
                    "slow_down" -> DevicePollResult.SlowDown(((map["interval"] as? Number)?.toInt() ?: 10))
                    "expired_token" -> DevicePollResult.Error("Device code expired. Start sign-in again.")
                    "access_denied" -> DevicePollResult.Error("GitHub authorization was cancelled.")
                    else -> DevicePollResult.Error((map["error_description"] as? String) ?: "Authorization error")
                }
            }
        }.getOrElse { DevicePollResult.Error(it.message ?: "Network error polling GitHub") }
    }

    suspend fun verifyUser(token: String): Result<GitHubUser> = withContext(Dispatchers.IO) {
        runCatching {
            val req = apiRequest(token, "https://api.github.com/user").get().build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401) throw TokenExpiredException("GitHub token expired or revoked. Please sign in again.")
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IOException("GitHub user check failed (HTTP ${resp.code})")
                val map = mapAdapter.fromJson(text) ?: throw IOException("Invalid user JSON")
                GitHubUser(
                    login = map["login"] as String,
                    name = map["name"] as? String,
                    email = map["email"] as? String
                )
            }
        }
    }

    suspend fun pushWorkspace(
        token: String,
        owner: String,
        repoName: String,
        branch: String,
        files: Map<String, String>,
        commitMessage: String,
        authorName: String,
        authorEmail: String
    ): Result<GitHubPushOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanMessage = LocalGitEngine.sanitizeCommitMessage(commitMessage)
            val createdNew = ensureRepositoryExists(token, owner, repoName)

            val refUrl = "https://api.github.com/repos/$owner/$repoName/git/ref/heads/$branch"
            var parentSha = fetchBranchHeadSha(token, refUrl)

            if (parentSha == null) {
                // Seed initial README via Contents API if repository has no commits yet
                putInitialSeedFile(token, owner, repoName, branch, authorName, authorEmail)
                parentSha = fetchBranchHeadSha(token, refUrl)
                    ?: throw IOException("Could not resolve branch HEAD for $owner/$repoName:$branch")
            }

            // Create git blobs for every workspace file
            val treeEntries = mutableListOf<Map<String, Any>>()
            for ((path, content) in files) {
                val blobPayload = mapOf(
                    "content" to Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP),
                    "encoding" to "base64"
                )
                val blobReq = apiRequest(token, "https://api.github.com/repos/$owner/$repoName/git/blobs")
                    .post(toJsonBody(blobPayload))
                    .build()
                val blobSha = executeJsonMap(blobReq)["sha"] as? String
                    ?: throw IOException("Failed to create Git blob for $path")
                treeEntries += mapOf(
                    "path" to path,
                    "mode" to "100644",
                    "type" to "blob",
                    "sha" to blobSha
                )
            }

            // Create new tree
            val treeReq = apiRequest(token, "https://api.github.com/repos/$owner/$repoName/git/trees")
                .post(toJsonBody(mapOf("tree" to treeEntries)))
                .build()
            val treeSha = executeJsonMap(treeReq)["sha"] as? String
                ?: throw IOException("Failed to create Git tree")

            // Create commit strictly with user's Git identity (zero AI attribution)
            val identity = mapOf("name" to authorName, "email" to authorEmail)
            val commitPayload = mapOf(
                "message" to cleanMessage,
                "tree" to treeSha,
                "parents" to listOf(parentSha),
                "author" to identity,
                "committer" to identity
            )
            val commitReq = apiRequest(token, "https://api.github.com/repos/$owner/$repoName/git/commits")
                .post(toJsonBody(commitPayload))
                .build()
            val commitSha = executeJsonMap(commitReq)["sha"] as? String
                ?: throw IOException("Failed to create Git commit")

            // Update branch ref
            val updateRefReq = apiRequest(token, "https://api.github.com/repos/$owner/$repoName/git/refs/heads/$branch")
                .patch(toJsonBody(mapOf("sha" to commitSha, "force" to false)))
                .build()
            executeJsonMap(updateRefReq)

            GitHubPushOutcome(
                owner = owner,
                repo = repoName,
                branch = branch,
                commitSha = commitSha,
                repoUrl = "https://github.com/$owner/$repoName",
                createdNewRepo = createdNew
            )
        }
    }

    @Suppress("UNCHECKED_CAST")
    suspend fun fetchWorkflowRuns(
        token: String,
        owner: String,
        repo: String
    ): Result<List<GitHubWorkflowRun>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = apiRequest(
                token,
                "https://api.github.com/repos/$owner/$repo/actions/runs?per_page=5"
            ).get().build()
            val map = executeJsonMap(req)
            val runsRaw = map["workflow_runs"] as? List<Map<String, Any>> ?: emptyList()

            val latestReleaseUrl = fetchLatestReleaseUrl(token, owner, repo)

            runsRaw.map { run ->
                val runId = (run["id"] as Number).toLong()
                val artifacts = fetchRunArtifacts(token, owner, repo, runId)
                GitHubWorkflowRun(
                    id = runId,
                    name = (run["name"] as? String) ?: "Build Workflow",
                    status = (run["status"] as? String) ?: "unknown",
                    conclusion = run["conclusion"] as? String,
                    htmlUrl = (run["html_url"] as? String) ?: "https://github.com/$owner/$repo/actions",
                    updatedAt = (run["updated_at"] as? String) ?: "",
                    artifacts = artifacts,
                    releaseDownloadUrl = latestReleaseUrl
                )
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun fetchRunArtifacts(
        token: String,
        owner: String,
        repo: String,
        runId: Long
    ): List<GitHubArtifactLink> {
        return runCatching {
            val req = apiRequest(
                token,
                "https://api.github.com/repos/$owner/$repo/actions/runs/$runId/artifacts"
            ).get().build()
            val map = executeJsonMap(req)
            val items = map["artifacts"] as? List<Map<String, Any>> ?: emptyList()
            items.map { item ->
                val artId = (item["id"] as Number).toLong()
                GitHubArtifactLink(
                    id = artId,
                    name = (item["name"] as? String) ?: "artifact",
                    sizeBytes = (item["size_in_bytes"] as? Number)?.toLong() ?: 0L,
                    htmlDownloadUrl = "https://github.com/$owner/$repo/actions/runs/$runId/artifacts/$artId"
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchLatestReleaseUrl(token: String, owner: String, repo: String): String? {
        return runCatching {
            val req = apiRequest(token, "https://api.github.com/repos/$owner/$repo/releases/latest").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val map = mapAdapter.fromJson(resp.body?.string().orEmpty()) ?: return null
                map["html_url"] as? String
            }
        }.getOrNull()
    }

    private fun ensureRepositoryExists(token: String, owner: String, repoName: String): Boolean {
        val checkReq = apiRequest(token, "https://api.github.com/repos/$owner/$repoName").get().build()
        client.newCall(checkReq).execute().use { resp ->
            if (resp.code == 401) throw TokenExpiredException("GitHub token expired or revoked.")
            if (resp.isSuccessful) return false
            if (resp.code != 404) throw IOException("Repository lookup failed (HTTP ${resp.code})")
        }

        val createPayload = mapOf(
            "name" to repoName,
            "private" to false,
            "auto_init" to true,
            "description" to "Android / Web workspace managed with StuGem"
        )
        val createReq = apiRequest(token, "https://api.github.com/user/repos")
            .post(toJsonBody(createPayload))
            .build()
        executeJsonMap(createReq)
        return true
    }

    @Suppress("UNCHECKED_CAST")
    private fun fetchBranchHeadSha(token: String, refUrl: String): String? {
        val req = apiRequest(token, refUrl).get().build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw TokenExpiredException("GitHub token expired or revoked.")
            if (!resp.isSuccessful) return null
            val map = mapAdapter.fromJson(resp.body?.string().orEmpty()) ?: return null
            val obj = map["object"] as? Map<String, Any> ?: return null
            return obj["sha"] as? String
        }
    }

    private fun putInitialSeedFile(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        authorName: String,
        authorEmail: String
    ) {
        val payload = mapOf(
            "message" to "Initialize repository",
            "branch" to branch,
            "content" to Base64.encodeToString("# $repo\n".toByteArray(Charsets.UTF_8), Base64.NO_WRAP),
            "committer" to mapOf("name" to authorName, "email" to authorEmail)
        )
        val req = apiRequest(token, "https://api.github.com/repos/$owner/$repo/contents/README.md")
            .put(toJsonBody(payload))
            .build()
        executeJsonMap(req)
    }

    private fun executeJsonMap(request: Request): Map<String, Any> {
        client.newCall(request).execute().use { resp ->
            if (resp.code == 401) throw TokenExpiredException("GitHub token expired or revoked.")
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("GitHub API HTTP ${resp.code}: ${text.take(240)}")
            }
            return mapAdapter.fromJson(text) ?: emptyMap()
        }
    }

    private fun apiRequest(token: String, url: String): Request.Builder =
        Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")

    private fun toJsonBody(payload: Map<String, Any>) =
        moshi.adapter(Any::class.java).toJson(payload).toRequestBody(jsonMedia)
}
