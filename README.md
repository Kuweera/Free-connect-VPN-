# FreeConnect VPN

Android VPN client built on Xray-core (primary) and WireGuard (secondary).

## Status
Milestone 2: link, JSON, file, QR and subscription import; encrypted storage; TCP port test. **No VPN functionality yet. The app does not carry or protect traffic.**

## Build
GitHub Actions runs `gradle test :app:assembleDebug` (Gradle 9.8.1, JDK 17) and publishes the debug APK as an artifact.

See [docs/PLAN.md](docs/PLAN.md).
