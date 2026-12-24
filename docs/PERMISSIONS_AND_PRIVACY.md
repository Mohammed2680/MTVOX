# Permissions, Privacy & Google Play Compliance

## Declared Permissions (`AndroidManifest.xml`)
| Permission | Type | Purpose |
|---|---|---|
| `INTERNET` | Normal | Diagnostics only (user-initiated Ping, HTTP 204 reachability, Speed Test with pre-test MB warning). |
| `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE` | Normal | Detect Wi-Fi / Mobile / Metered / Offline transitions and VPN state. |
| `PACKAGE_USAGE_STATS` | Special (User Settings) | Official `NetworkStatsManager` per-app and per-network data usage totals. |
| `POST_NOTIFICATIONS` | Runtime (API 33+) | Quota alerts, anomaly spikes, VPN conflict warning, active firewall notification. |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | Normal (FGS subtype declared) | Required strictly while the user-enabled local `VpnService` firewall is running. |
| `RECEIVE_BOOT_COMPLETED` | Normal | Reschedule periodic `WorkManager` usage sync cleanly after reboot/update. |

## Minimized Visibility & Storage
- Uses `<queries>` for `ACTION_MAIN` / `CATEGORY_LAUNCHER` apps instead of broad `QUERY_ALL_PACKAGES` (note: if full non-launchable system-package visibility is ever required for Play production, add a formal Google Play Core Functionality declaration for `QUERY_ALL_PACKAGES`).
- Uses zero-permission `FileProvider` cache sharing for PDF/CSV reports — no `READ_EXTERNAL_STORAGE` or `READ_MEDIA_*` permissions requested.
- No Dynamic Code Loading (DCL), no ads, no trackers, no user accounts, no cloud uploads.

## Google Play Data Safety Summary
- **Data collected externally**: None (0 bytes uploaded to any developer server).
- **Local-only processing**: App list, usage stats, plans, alerts, speed tests, and firewall rules remain strictly on-device in SQLite/Room.
- **VpnService policy compliance**: Explicit prominent disclosure dialog shown before `VpnService.prepare()` explaining strictly local packet filtering with no remote tunnel.
