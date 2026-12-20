package com.stugem.workspace

import java.io.File

object ProjectScaffolder {

    fun scaffoldProject(
        projectDir: File,
        projectId: String,
        displayName: String,
        type: ProjectScaffoldType
    ) {
        when (type) {
            ProjectScaffoldType.ANDROID_COMPOSE -> scaffoldAndroidCompose(projectDir, projectId, displayName)
            ProjectScaffoldType.WEB_APP -> scaffoldWebApp(projectDir, projectId, displayName)
        }
    }

    fun generateAndroidActionsWorkflow(appName: String): String = """
        name: Build Signed Android Release

        on:
          push:
            branches: [ "main", "master" ]
          workflow_dispatch:

        jobs:
          build-release:
            runs-on: ubuntu-latest
            steps:
              - name: Checkout repository
                uses: actions/checkout@v4

              - name: Verify required signing secrets (fail-closed)
                env:
                  KEYSTORE_BASE64: ${'$'}{{ secrets.KEYSTORE_BASE64 }}
                  STORE_PASSWORD: ${'$'}{{ secrets.STORE_PASSWORD }}
                  KEY_ALIAS: ${'$'}{{ secrets.KEY_ALIAS }}
                  KEY_PASSWORD: ${'$'}{{ secrets.KEY_PASSWORD }}
                run: |
                  if [ -z "${'$'}KEYSTORE_BASE64" ] || [ -z "${'$'}STORE_PASSWORD" ] || [ -z "${'$'}KEY_ALIAS" ] || [ -z "${'$'}KEY_PASSWORD" ]; then
                    echo "ERROR: Missing required release signing secrets (KEYSTORE_BASE64, STORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD). Failing closed."
                    exit 1
                  fi

              - name: Set up JDK 17
                uses: actions/setup-java@v4
                with:
                  distribution: temurin
                  java-version: '17'
                  cache: gradle

              - name: Decode upload keystore
                env:
                  KEYSTORE_BASE64: ${'$'}{{ secrets.KEYSTORE_BASE64 }}
                run: |
                  echo "${'$'}KEYSTORE_BASE64" | base64 --decode > "${'$'}GITHUB_WORKSPACE/release-keystore.jks"

              - name: Run unit tests
                run: ./gradlew testDebugUnitTest

              - name: Build signed release APK and AAB
                env:
                  KEYSTORE_PATH: ${'$'}{{ github.workspace }}/release-keystore.jks
                  STORE_PASSWORD: ${'$'}{{ secrets.STORE_PASSWORD }}
                  KEY_ALIAS: ${'$'}{{ secrets.KEY_ALIAS }}
                  KEY_PASSWORD: ${'$'}{{ secrets.KEY_PASSWORD }}
                run: ./gradlew assembleRelease bundleRelease

              - name: Clean up decoded keystore
                if: always()
                run: rm -f "${'$'}GITHUB_WORKSPACE/release-keystore.jks"

              - name: Upload signed APK artifact
                uses: actions/upload-artifact@v4
                with:
                  name: ${appName.lowercase().replace(Regex("[^a-z0-9-]"), "-")}-release-apk
                  path: app/build/outputs/apk/release/*.apk
                  if-no-files-found: error

              - name: Upload signed AAB artifact
                uses: actions/upload-artifact@v4
                with:
                  name: ${appName.lowercase().replace(Regex("[^a-z0-9-]"), "-")}-release-aab
                  path: app/build/outputs/bundle/release/*.aab
                  if-no-files-found: error
    """.trimIndent() + "\n"

    private fun scaffoldAndroidCompose(projectDir: File, projectId: String, displayName: String) {
        val pkgSegment = projectId.replace(Regex("[^a-z0-9]"), "").ifEmpty { "starter" }
        val files = mapOf(
            ".github/workflows/build.yml" to generateAndroidActionsWorkflow(displayName),
            "settings.gradle.kts" to """
                rootProject.name = "$displayName"
                include(":app")
            """.trimIndent() + "\n",
            "app/build.gradle.kts" to """
                plugins {
                    id("com.android.application")
                    id("org.jetbrains.kotlin.plugin.compose")
                }

                android {
                    namespace = "dev.workspace.$pkgSegment"
                    compileSdk = 35

                    defaultConfig {
                        applicationId = "dev.workspace.$pkgSegment"
                        minSdk = 24
                        targetSdk = 35
                        versionCode = 1
                        versionName = "0.1.0"
                    }
                }
            """.trimIndent() + "\n",
            "app/src/main/java/dev/workspace/$pkgSegment/MainActivity.kt" to """
                package dev.workspace.$pkgSegment

                import android.os.Bundle
                import androidx.activity.ComponentActivity
                import androidx.activity.compose.setContent
                import androidx.compose.material3.MaterialTheme
                import androidx.compose.material3.Surface
                import androidx.compose.material3.Text

                class MainActivity : ComponentActivity() {
                    override fun onCreate(savedInstanceState: Bundle?) {
                        super.onCreate(savedInstanceState)
                        setContent {
                            MaterialTheme {
                                Surface {
                                    Text(text = "$displayName v0.1.0")
                                }
                            }
                        }
                    }
                }
            """.trimIndent() + "\n",
            "README.md" to """
                # $displayName

                Version: `0.1.0` (`versionCode = 1`)

                Built and managed inside StuGem. Push to GitHub to trigger `.github/workflows/build.yml`.
            """.trimIndent() + "\n"
        )
        files.forEach { (rel, content) ->
            val target = File(projectDir, rel)
            target.parentFile?.mkdirs()
            target.writeText(content, Charsets.UTF_8)
        }
    }

    private fun scaffoldWebApp(projectDir: File, projectId: String, displayName: String) {
        val files = mapOf(
            "index.html" to """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>$displayName</title>
                  <link rel="stylesheet" href="styles.css" />
                </head>
                <body>
                  <main class="shell">
                    <div class="badge">Localhost Preview • v0.1.0</div>
                    <h1>$displayName</h1>
                    <p>Served directly from your local StuGem workspace on <code>127.0.0.1</code>.</p>
                    <section class="calc-card">
                      <div id="display" class="display">0</div>
                      <div class="grid">
                        <button onclick="clearDisplay()" class="fn">C</button>
                        <button onclick="appendVal('/')" class="op">/</button>
                        <button onclick="appendVal('*')" class="op">*</button>
                        <button onclick="backspace()" class="fn">DEL</button>
                        <button onclick="appendVal('7')">7</button>
                        <button onclick="appendVal('8')">8</button>
                        <button onclick="appendVal('9')">9</button>
                        <button onclick="appendVal('-')" class="op">-</button>
                        <button onclick="appendVal('4')">4</button>
                        <button onclick="appendVal('5')">5</button>
                        <button onclick="appendVal('6')">6</button>
                        <button onclick="appendVal('+')" class="op">+</button>
                        <button onclick="appendVal('1')">1</button>
                        <button onclick="appendVal('2')">2</button>
                        <button onclick="appendVal('3')">3</button>
                        <button onclick="evaluateExpr()" class="eq">=</button>
                        <button onclick="appendVal('0')" class="zero">0</button>
                        <button onclick="appendVal('.')">.</button>
                      </div>
                    </section>
                  </main>
                  <script src="app.js"></script>
                </body>
                </html>
            """.trimIndent() + "\n",
            "styles.css" to """
                :root {
                  --bg: #0b0e14;
                  --panel: #131926;
                  --border: #232c3f;
                  --cyan: #38bdf8;
                  --emerald: #34d399;
                  --text: #e2e8f0;
                  --muted: #94a3b8;
                }
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  font-family: system-ui, -apple-system, sans-serif;
                  background: var(--bg);
                  color: var(--text);
                  display: flex;
                  justify-content: center;
                  padding: 24px 16px;
                }
                .shell { width: 100%; max-width: 380px; }
                .badge {
                  display: inline-block;
                  padding: 4px 10px;
                  border-radius: 999px;
                  border: 1px solid var(--border);
                  color: var(--emerald);
                  font-size: 12px;
                  font-weight: 600;
                }
                h1 { margin: 12px 0 6px; font-size: 24px; }
                p { margin: 0 0 18px; color: var(--muted); font-size: 14px; }
                .calc-card {
                  background: var(--panel);
                  border: 1px solid var(--border);
                  border-radius: 16px;
                  padding: 16px;
                }
                .display {
                  background: #090c11;
                  border: 1px solid var(--border);
                  border-radius: 10px;
                  padding: 16px;
                  text-align: right;
                  font-size: 28px;
                  font-family: ui-monospace, monospace;
                  margin-bottom: 12px;
                  overflow-x: auto;
                }
                .grid {
                  display: grid;
                  grid-template-columns: repeat(4, 1fr);
                  gap: 8px;
                }
                button {
                  min-height: 48px;
                  border-radius: 10px;
                  border: 1px solid var(--border);
                  background: #1b2436;
                  color: var(--text);
                  font-size: 18px;
                  font-weight: 600;
                  cursor: pointer;
                }
                button.op { color: var(--cyan); }
                button.fn { color: #fbbf24; }
                button.eq { background: var(--cyan); color: #081019; grid-row: span 2; }
                button.zero { grid-column: span 2; }
            """.trimIndent() + "\n",
            "app.js" to """
                let expr = '';
                const display = document.getElementById('display');
                function render() { display.textContent = expr || '0'; }
                function appendVal(v) { expr += v; render(); }
                function clearDisplay() { expr = ''; render(); }
                function backspace() { expr = expr.slice(0, -1); render(); }
                function evaluateExpr() {
                  if (!/^[0-9+\-*/.() ]+$/.test(expr)) {
                    display.textContent = 'Err';
                    expr = '';
                    return;
                  }
                  try {
                    const result = Function('"use strict";return (' + expr + ')')();
                    expr = String(Number.isFinite(result) ? result : 'Err');
                    render();
                  } catch (e) {
                    display.textContent = 'Err';
                    expr = '';
                  }
                }
            """.trimIndent() + "\n",
            "README.md" to """
                # $displayName

                Local web workspace previewed inside StuGem on `http://127.0.0.1`.
            """.trimIndent() + "\n"
        )
        files.forEach { (rel, content) ->
            val target = File(projectDir, rel)
            target.parentFile?.mkdirs()
            target.writeText(content, Charsets.UTF_8)
        }
    }
}

object MasterPromptBuilder {
    fun buildReadyToPastePrompt(
        userInstruction: String,
        project: WorkspaceProject,
        existingFilePaths: List<String>
    ): String {
        val fileTreeSnippet = if (existingFilePaths.isEmpty()) {
            "(empty workspace)"
        } else {
            existingFilePaths.take(40).joinToString("\n") { "- $it" }
        }
        return buildString {
            appendLine("## Task Instruction")
            appendLine(userInstruction.trim())
            appendLine()
            appendLine("## Active Workspace Context")
            appendLine("- Project: ${project.name} (${project.type.name})")
            appendLine("- Branch: ${project.branch}")
            appendLine("- Existing files:")
            appendLine(fileTreeSnippet)
            appendLine()
            appendLine("## Mandatory Delivery Rules")
            appendLine("1. Output COMPLETE, buildable, GitHub-ready repo files step by step. Zero TODOs, zero placeholders, zero mock stats.")
            appendLine("2. Prefix every file block with `--- relative/path/to/File.ext ---` followed immediately by a fenced code block so StuGem imports each file cleanly into the workspace.")
            appendLine("3. Zero hard-coded secrets, keys, passwords, or tokens. Use environment variables or GitHub Actions Secrets.")
            appendLine("4. Zero AI attribution lines in comments, commits, workflows, or README. Do not create any LICENSE file.")
            appendLine("5. Keep version consistent (`0.1.0`, `versionCode = 1`) and include `.github/workflows/build.yml` for Android projects (fail-closed if signing secrets are missing).")
        }.trim()
    }
}
