# FreeConnect VPN

Android VPN client built on Xray-core (primary) and WireGuard (secondary).

## Status
Milestone 3 step 1: VpnService, TUN and Xray (libXray v26.11.9, MIT; Xray-core, MPL-2.0) are wired up; awaiting device verification. No reconnection yet. **No VPN functionality yet. The app does not carry or protect traffic.**

## Build
GitHub Actions runs `gradle test :app:assembleDebug` (Gradle 9.8.1, JDK 17) and publishes the debug APK as an artifact.

See [docs/PLAN.md](docs/PLAN.md).
