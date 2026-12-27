# Plan

## Folder structure
    app/                 entry point, navigation, theme          (M1)
    core/common/         connection state, formatting            (M1)
    core/config/         link parsing, server list rules         (M2)
    core/database/       encrypted server file                   (M2)
    core/network/        subscriptions, reachability             (M2)
    feature/home/        status screen                           (M1)
    feature/servers/     server list                             (M1 empty, M2)
    feature/importer/    links, JSON, QR                         (M2)
    feature/settings/    preferences                             (M1)
    vpn/service/         VpnService, engine interface            (M3)
    vpn/xray/            libXray adapter                         (M3)
    vpn/wireguard/       WireGuard adapter                       (M6)
Modules are added when they get real code.

## Architecture
UI (Compose) -> ViewModel (StateFlow) -> repositories / VPN controller -> engine interface.
Features depend on core, never on an engine. The VPN service runs in the foreground and is
the only source of connection state. Connected requires a passing health check through the proxy.

## Versions
AGP 9.5.3, Gradle 9.8.1, Kotlin 2.4.21, Compose BOM 2026.11.01, activity-compose 1.13.0,
zxing-android-embedded 4.3.0, compileSdk 37.1, targetSdk 36, minSdk 26, JDK 17.

## Xray integration research (before M3)
- Candidate A: XTLS/libXray (MIT, official XTLS wrapper, accepts the TUN fd via `xray.tun.fd`). Preferred.
  Build the AAR from a pinned tag in CI with Go and gomobile.
- Candidate B: 2dust/AndroidLibXrayLite (LGPL-3.0, publishes AARs).
- Verify: Xray-core licence (MPL-2.0) notices, socket protect() to avoid loops, DNS handling,
  UDP, APK size, memory on 2 GB RAM, armeabi-v7a and arm64-v8a builds.

## GitHub Actions
Test and build on push and pull request; upload debug APK. Release signing later, from repository secrets.

## Testing
JVM unit tests for parsing and state logic; instrumented tests for service lifecycle and permission;
manual device tests for external IP, DNS leaks, UDP and network switching.

## Risks
- libXray only supports the latest Xray-core, so upgrades can break the API.
- Tecno (HiOS) battery management may kill the VPN service.
- 2 GB RAM limits memory use.
- Debug signing key comes from the DEBUG_KEYSTORE_B64 secret; without it each build gets a new key.
- Public community servers can observe or abuse user traffic.
- Play Store has a dedicated VpnService policy if publishing there.
