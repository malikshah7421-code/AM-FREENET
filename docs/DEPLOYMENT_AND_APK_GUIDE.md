# AM Freenet Architecture, APK Build & Deployment Guide

## 1. Android Application Architecture (MVVM + Clean Architecture)
- **Presentation (`com.example.ui.*`)**: Jetpack Compose + Material 3 (Professional White default theme + Dark Mode toggle, `Plus Jakarta Sans` & `JetBrains Mono` typography, adaptive `NavigationBar` / `NavigationRail`).
- **State (`com.example.viewmodel.*`)**: `MainViewModel` using `StateFlow` + two-tier Firestore Flow error unwrapping (`UiState`).
- **Domain & Data (`com.example.data.*`, `com.example.model.*`)**: `FreenetRepository` (Firestore real-time global Sender discovery, transactional Receiver join/leave, activity history, profile settings) + `PreferencesRepository` (DataStore).
- **Networking & VPN (`com.example.network.*`, `com.example.vpn.*`)**:
  - `AmFreenetVpnService` + `TunPacketEngine`: Real `VpnService` TUN interface (`10.88.0.2/24`, IPv6 `fd88::2/64`, DNS `1.1.1.1`/`8.8.8.8`), `protect()`-isolated UDP/TCP forwarding, SOCKS5 relay support, mutually exclusive **Independent VPN Mode** and **Receiver Connection Mode**.
  - `SenderSharingService`: `ForegroundService` (`dataSync`) with embedded SOCKS5 relay, `FairBandwidthScheduler` (Deficit Round-Robin equal bandwidth sharing), `QuotaEnforcer`, `TrafficStats` metering, and 15s Firestore heartbeats.
  - `ZeroBalanceProber`: Lightweight (< 2 KB) DNS + TLS + Relay bootstrap reachability prober.

## 2. Building the Installable Android APK
1. Debug APK (ready to install via `adb install` or Android Studio):
   ```bash
   gradle :app:assembleDebug
   ```
   Output: `app/build/outputs/apk/debug/app-debug.apk`
2. Release APK / AAB:
   Configure `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` environment variables, then run:
   ```bash
   gradle :app:assembleRelease
   ```

## 3. Deploying the Self-Hosted Relay & VPN Gateway (`/backend`)
1. Copy `/backend/docker-compose.yml` to a Linux VPS with public IP and open ports `8080/tcp` (REST/WS), `1080/tcp` (SOCKS5 Relay), and `51820/udp` (WireGuard).
2. Run `./backend/deploy.sh`.
3. Enter your Gateway Base URL and Relay Host/Port in AM Freenet **Settings -> Relay & VPN Endpoints**.
