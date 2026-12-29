plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.4.0"
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = "com.github.agylauncher"
version = "1.1.0"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        webstorm("2024.3")
        bundledPlugin("org.jetbrains.plugins.terminal")
        javaCompiler("243.21565.193")
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        freeCompilerArgs.add("-Xskip-metadata-version-check")
    }
}

intellijPlatform {
    buildSearchableOptions = false

    pluginConfiguration {
        id = "com.github.liliangan.agylauncher"
        name = "Agy Launcher"
        version = "1.1.0"
        description = """
            <p><strong>Unofficial launcher for Antigravity CLI (<code>agy</code>).</strong> Launch <code>agy</code> inside JetBrains IDE's built-in Terminal and send file, line-range, diagnostic, or console log references directly from context menus, <code>Alt + Enter</code> quick fixes, or a Quick Ask popup. Supports English and Simplified Chinese (<code>zh_CN</code>).</p>
            <h3>Features</h3>
            <ul>
              <li><strong>One-click / Shortcut Launch</strong>: Open or focus the Antigravity Terminal tab via the toolbar icon, <em>Tools &rarr; Agy Launcher</em>, or shortcut (<code>Alt + Shift + A</code> on Windows/Linux, <code>Option + Shift + A</code> on macOS).</li>
              <li><strong>Quick Ask Popup</strong>: Press <code>Alt + Shift + Q</code> (macOS: <code>Option + Shift + Q</code>) to open an inline prompt popup with the active file/line references (including multi-caret selections) attached, built-in presets (Explain / Fix / Review / Tests), and instant submission.</li>
              <li><strong>Send File &amp; Line References</strong>: Right-click files in Project View, Editor, or Editor Tabs (or press <code>Alt + Shift + S</code> on Windows/Linux, <code>Option + Shift + S</code> on macOS) to send file paths and selected line ranges (supports multi-caret selections such as <code>package.json:10-16 package.json:24-29</code>) to the active terminal.</li>
              <li><strong>Send Diagnostics &amp; Alt+Enter Fix</strong>: Press <code>Alt + Enter</code> (<code>Option + Enter</code>) on any error/warning underline to ask Antigravity to fix it immediately, send diagnostics for the current line or multi-caret selections (<code>Alt + Shift + D</code>), or batch-send all errors in the current file.</li>
              <li><strong>Send Console &amp; Terminal Logs</strong>: Select build errors, test failures, or stack traces in Run/Debug/Build consoles (including Vite/npm PTY consoles) or built-in Terminal tabs and send them via context menu or <code>Alt + Shift + L</code> (macOS: <code>Option + Shift + L</code>) as clean fenced blocks with smart source labels for named consoles.</li>
              <li><strong>Status Bar Context, Cache &amp; Quota Monitor</strong>: Passively monitors the <code>Antigravity</code> terminal and <code>statusLine</code> telemetry in two stacked rows: the top row shows context usage and cache hit rate (<code>Ctx --% | Cache --%</code>), and the second row shows the 5h and weekly remaining quota (<code>5h Quota --% | Weekly --%</code>). Features <code>⚠️</code> alerts for high context (<code>&gt;= 80%</code>) or low quota (<code>&lt;= 20%</code>), hover tooltip with all quota pools and reset countdowns, left-click <code>/context</code> refresh with auto-close, and right-click actions menu (<code>/context</code> &amp; <code>/compact</code>).</li>
              <li><strong>Customizable Settings &amp; Custom CLI Compatibility</strong>: Configure the executable path (defaults to <code>agy</code>; also works with custom CLIs like <code>claude</code> or <code>codex</code> by automatically skipping <code>agy</code>-specific flags and status bar telemetry), default arguments, terminal tab title, <code>@</code> prefix, relative paths, auto-launch, terminal focus behavior on send, and status bar monitor options under <em>Settings &rarr; Tools &rarr; Agy Launcher</em>.</li>
              <li><strong>Bilingual UI</strong>: Automatically follows the IDE language (English / Simplified Chinese).</li>
            </ul>
            <h3>Shortcuts</h3>
            <table>
              <thead>
                <tr>
                  <th>Action</th>
                  <th>Windows / Linux</th>
                  <th>macOS</th>
                </tr>
              </thead>
              <tbody>
                <tr>
                  <td>Launch / Focus Antigravity CLI</td>
                  <td><code>Alt + Shift + A</code></td>
                  <td><code>Option + Shift + A</code></td>
                </tr>
                <tr>
                  <td>Quick Ask Antigravity</td>
                  <td><code>Alt + Shift + Q</code></td>
                  <td><code>Option + Shift + Q</code></td>
                </tr>
                <tr>
                  <td>Send File Reference to Antigravity</td>
                  <td><code>Alt + Shift + S</code></td>
                  <td><code>Option + Shift + S</code></td>
                </tr>
                <tr>
                  <td>Send Diagnostic / Error to Antigravity</td>
                  <td><code>Alt + Shift + D</code></td>
                  <td><code>Option + Shift + D</code></td>
                </tr>
                <tr>
                  <td>Send Selected Console / Terminal Log</td>
                  <td><code>Alt + Shift + L</code></td>
                  <td><code>Option + Shift + L</code></td>
                </tr>
              </tbody>
            </table>
            <p>All shortcuts can be customized in <em>Settings &rarr; Keymap &rarr; Plugins &rarr; Agy Launcher</em>.</p>
        """.trimIndent()
        changeNotes = """
            <h3>1.1.0</h3>
            <ul>
              <li>Added <strong>Quick Ask Popup</strong> (<code>Alt + Shift + Q</code> / <code>Option + Shift + Q</code>) with automatic file/line context attachment, quick presets (Explain / Fix / Review / Tests), and direct submission.</li>
              <li>Added <strong>Alt+Enter / Option+Enter Quick Fix</strong> intention on editor error/warning underlines and a <strong>Send All File Errors</strong> action.</li>
              <li>Added <strong>Send Selected Log to Antigravity</strong> (<code>Alt + Shift + L</code> / <code>Option + Shift + L</code>) across regular consoles, Vite/npm PTY consoles, classic Terminal tabs, and New Terminal with ANSI cleanup, safe code-fence wrapping, and smart source labels for named consoles/tabs.</li>
              <li>Added <strong>multi-caret selection</strong> support across Quick Ask, file reference sending, and editor diagnostics.</li>
              <li>Replaced fixed <code>1200ms</code> auto-launch delay with active terminal readiness polling, added a setting to keep editor focus when appending references, and added seamless compatibility when switching the executable to other CLIs (such as <code>claude</code> or <code>codex</code>).</li>
            </ul>
            <h3>1.0.2</h3>
            <ul>
              <li>Changed sent file and diagnostic line suffix format from <code>#L10-L25</code> to <code>:10-25</code> (and <code>:42</code> for single lines) to align with native IDE terminal hyperlink navigation, and trimmed trailing empty line selections.</li>
              <li>Wrapped inserted references and diagnostics with Bracketed Paste sequences when enabled in the active terminal to prevent character-by-character redraw flicker.</li>
            </ul>
            <h3>1.0.1</h3>
            <ul>
              <li>Show the status bar metrics widget only after launching Antigravity via the plugin, and automatically hide it &amp; stop polling when the terminal tab is closed.</li>
              <li>Fixed Orchestrator mode quota matching so the status bar displays Gemini 5h and weekly remaining quotas instead of falling back to third-party (<code>3p</code>) buckets.</li>
              <li>Removed the inaccurate output speed estimation from the status bar and tooltip, keeping only accurate official telemetry (context usage, cache hit rate, and 5h/weekly quotas).</li>
            </ul>
            <h3>1.0.0</h3>
            <ul>
              <li>Initial release: launch/focus Antigravity CLI in built-in Terminal, send file/line references, send editor diagnostics/errors, and monitor context usage, cache hit rate, output speed &amp; remaining quota in the status bar.</li>
              <li>Added toolbar, Tools menu, and context menu integrations with light/dark theme icons.</li>
              <li>Added English and Simplified Chinese localization.</li>
            </ul>
        """.trimIndent()
        vendor {
            name = providers.gradleProperty("pluginVendorName").orElse("Agy Launcher Contributors")
            email = providers.gradleProperty("pluginVendorEmail")
            url = providers.gradleProperty("pluginVendorUrl")
        }
        ideaVersion {
            sinceBuild = "243"
            untilBuild = provider { null }
        }
    }

    signing {
        certificateChain = providers.environmentVariable("CERTIFICATE_CHAIN")
        privateKey = providers.environmentVariable("PRIVATE_KEY")
        password = providers.environmentVariable("PRIVATE_KEY_PASSWORD")
    }

    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
    }

    pluginVerification {
        ides {
            recommended()
        }
    }
}
