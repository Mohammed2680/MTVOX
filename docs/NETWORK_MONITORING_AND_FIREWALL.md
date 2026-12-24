# Network Monitoring Engine & Local Firewall Documentation

## Data Sources & Anti-Double-Counting Contract
1. **`NetworkStatsManager`** (`NETWORK_STATS_MANAGER`):
   - Primary source for historical Wi-Fi / Mobile totals, per-UID RX/TX, and Foreground vs Background buckets (`STATE_FOREGROUND` vs `STATE_DEFAULT`).
   - Requires user-granted `PACKAGE_USAGE_STATS`. When missing, MTVOX displays an explicit permission-required state instead of fabricating zeroes.
   - `querySummaryForDevice()` is reconciled against summed per-UID buckets; only the positive delta is stored under `android.system_other` to prevent double counting.
2. **`TrafficStats`** (`TRAFFIC_STATS_DELTA`):
   - Used strictly for **live download/upload speed indicators** (`bytes/sec`) via successive timestamped deltas.
   - Detects `UNSUPPORTED (-1)` and reboot counter resets cleanly.
3. **`ConnectivityManager`**:
   - Tracks active transport (`WIFI`, `MOBILE`, `ETHERNET`, `NONE`), metered status, validation status, VPN presence, and foreign VPN conflicts.
   - Opens/closes `network_sessions` and logs `network_events` on real transitions.
4. **Known System Limits**:
   - Shared-UID apps are reported by Android at UID level (flagged in UI with `UID×N`).
   - System counters may differ slightly from carrier billing cycles or report delayed aggregation on some OEM ROMs.
   - Foreground/background attribution depends on Android version and bucket availability.

## Local `VpnService` Firewall Design
- **Strictly local**: Zero traffic is routed to any external VPN server.
- **Per-app enforcement**:
  - `BLOCKLIST` mode passes blocked packages via `addAllowedApplication(pkg)` so all allowed apps bypass the TUN completely at native speed.
  - `ALLOWLIST` mode passes allowed packages (plus MTVOX itself) via `addDisallowedApplication(pkg)` so all other apps enter the local sinkhole.
- **IPv4 / IPv6 / DNS / MTU**: Configured with `10.215.173.1/30` (`0.0.0.0/0`), `fd00:1:fd00:1:fd00:1:fd00:1/128` (`::/0`), local DNS `10.215.173.2`, MTU `1500`.
- **Packet handling**: The local reader loop drops blocked packets and logs rate-limited IPv4/IPv6 TCP/UDP/ICMP events to `network_events`.
- **VPN conflict & fault safety**: `onRevoke()` stops the firewall, logs `FIREWALL_CONFLICT`, posts a notification, and never breaks base device internet.

## Real-Device Test Checklist (Phase 7 QA)
Verify on physical hardware (multiple Android versions & OEMs):
1. Device reboot + `MY_PACKAGE_REPLACED` update preserves Room history.
2. Force-close & reopen retains plans, alerts, and firewall rules.
3. Airplane mode / offline transitions log cleanly and trigger alerts if enabled.
4. Wi-Fi ↔ Mobile switches rebuild `WIFI_ONLY` / `MOBILE_ONLY` firewall rules.
5. Revoking Usage Access shows explicit permission banner (no fake zeroes).
6. Starting a third-party VPN triggers `onRevoke()` conflict handling cleanly.
7. Battery saver / Doze background sync stability with WorkManager.
8. IPv4, IPv6, TCP, and UDP traffic enforcement for allowed vs blocked apps.
