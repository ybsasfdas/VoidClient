# VoidClient

A custom high-FPS Minecraft launcher built on the open-source [OneClient / OneLauncher](https://github.com/Polyfrost/OneLauncher) v2.16.1 codebase (GPL-3.0), tuned for **240 Hz frame-time smoothness** and **Polydium (Sodium + Vulkan merged)**.

## What's Added in VoidClient
- **Full OneClient feature set preserved:** Microsoft & offline auth, OneClient curated bundles (including **Polydium**), Modrinth & CurseForge browsing, shared/dedicated clusters, modpacks, and OneConfig/Poly+ support.
- **Isolated data folder:** Stores everything under `%APPDATA%\Void\VoidClient` (`voidclient://` URL scheme) so it never touches your existing OneClient install.
- **VoidGlass Theme & Branding:** Obsidian-violet **VoidGlass Dark** & **VoidGlass Light** themes, custom VoidClient geometric vector wordmark, and multi-res Windows icon.
- **Polydium (Sodium + Vulkan) Controls:** Built-in Graphics Renderer selector in **Settings -> Minecraft** (`Polydium Vulkan`, `OpenGL`, `Manual`) that configures Polydium's Vulkan backend and discrete GPU automatically before launch.
- **Java 25 Smoothness Profiles:**
  - **Smooth 240 Hz (Default):** Generational ZGC (`<1 ms` pauses) + `-XX:+UseCompactObjectHeaders` + `-XX:+AlwaysPreTouch` + pre-committed `-Xms` (enabled even on 16 GB RAM machines).
  - **Max Raw FPS:** Tuned low-pause G1GC (`MaxGCPauseMillis=15`, `G1NewSizePercent=20`, `G1ReservePercent=20`, `G1HeapRegionSize=16M`) + Compact Object Headers.
  - **Stock OneClient:** Original launcher heuristics.
- **Native Non-Admin Windows Boost:** Automatically sets Minecraft `javaw.exe` to **Above Normal** priority, disables Windows EcoQoS/Efficiency Mode throttling, and holds **1 ms Windows timer resolution** (`timeBeginPeriod(1)`) while playing.
- **Zero-Overhead Game Mode:** Auto-hides the Skia launcher window and stops live game-log streaming on launch so your GPU stays 100% focused on Minecraft.
- **One-Click Void Optimizer:** Tunes Polydium, Sodium (`cpu_render_ahead_limit: 1`, balanced `chunk_builder_threads`), C2ME worker parallelism, and `options.txt` from **Settings -> Minecraft**.
- **Clean & Private:** Upstream Polyfrost Sentry telemetry and auto-updater are disabled so VoidClient never overwrites itself.

## Building `VoidClient.exe` (No Admin Required — GitHub Actions)
1. Push this folder to a GitHub repository (private or public).
2. Open the **Actions** tab and run **Build VoidClient (Windows x64)** (it also runs automatically on push to `main`).
3. Download **`VoidClient-Windows-x64.zip`** from the workflow run's Artifacts, extract it anywhere (e.g. `%LOCALAPPDATA%\VoidClient`), and run **`VoidClient.exe`**.

### Local Build (if Rust 1.97+ & MSVC Build Tools are installed)
```sh
cargo build --release --bin oneclient_app
```

## Migrating Your Existing OneClient Mods & Polydium Setup
Run the included PowerShell script (no admin rights required; leaves OneClient untouched):
```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\migrate-from-oneclient.ps1
```
Add `-TrimOverheadMods` to also disable duplicate/debug mods (`CrashPatch`, `StackDeobfuscatorFabric`, `mixintrace`) and re-enable `Ixeris` in VoidClient's copy.

## License
GNU General Public License v3.0 (`GPL-3.0-only`). Derived from [Polyfrost/OneLauncher](https://github.com/Polyfrost/OneLauncher) v2.16.1.
