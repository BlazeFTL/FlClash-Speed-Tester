<p align="center">
  <img src="docs/banner.svg" alt="FlClash Speed Tester" width="100%">
</p>

<p align="center">
  <a href="../../releases/latest"><img src="https://img.shields.io/badge/Download-Latest_APK-007AFF?style=for-the-badge&logo=android&logoColor=white" alt="Download"></a>
  <a href="../../actions/workflows/build.yml"><img src="https://img.shields.io/badge/Build-GitHub_Actions-66697A?style=for-the-badge&logo=githubactions&logoColor=white" alt="Build"></a>
</p>

## Screenshots

<p align="center">
  <img src="docs/screenshots/proxies.webp" width="24%" alt="Proxies">
  <img src="docs/screenshots/profiles.webp" width="24%" alt="Profiles">
  <img src="docs/screenshots/speed-test.webp" width="24%" alt="Speed test settings">
  <img src="docs/screenshots/theme.webp" width="24%" alt="Theme settings">
</p>

## Features

| | |
|:-:|---|
| <img src="docs/icons/speed.svg" width="40"> | **Speed test**<br>Real download speed per proxy. Custom links, 1–32 connections, 3–60 seconds. |
| <img src="docs/icons/ping.svg" width="40"> | **Ping test**<br>Checks all proxies in parallel. Can hide timeouts. |
| <img src="docs/icons/profiles.svg" width="40"> | **Profiles**<br>Import local files or subscription links. |
| <img src="docs/icons/scripts.svg" width="40"> | **Scripts**<br>JavaScript overrides for your config. |
| <img src="docs/icons/theme.svg" width="40"> | **Theming**<br>Light, dark, pure black, accent colors, floating or docked bar. |

## Quick start

1. Install the APK from [Releases](../../releases/latest). Most phones need `arm64-v8a`. Use `universal` if unsure.
2. Add a profile in **Profiles**.
3. Turn your VPN off.
4. Open **Proxies**, tap **Test ping**, then **Speed test**.

## Build

Open **Actions → Build APK → Run workflow**.

| Option | What it does |
|---|---|
| Make a GitHub release | Publishes the APK with an auto changelog |
| Bump version | `1.0.0` → `1.0.1` … `1.0.9` → `1.1.0` |
| Reduce APK size | R8 and resource shrinking (on by default) |
| UPX-compress core | Smaller `libmihomo.so`. Experimental |

Test builds are `arm64-v8a` only. Releases include `arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86` and `universal`.

APKs are uploaded directly, not zipped.

**Signing:** every build uses `app/signing.p12`, so updates install over each other. No secrets needed.

> This key is public if the repository is public. Anyone can sign an APK with it, so install builds only from this repository.

## Credits

Powered by [mihomo](https://github.com/MetaCubeX/mihomo).
