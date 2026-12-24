# MTVOX Architecture Overview

## Pattern & Layer Separation
MTVOX follows **Clean Architecture + MVVM** built exclusively with **Kotlin + Jetpack Compose + Material Design 3** (no WebView, no external server, no Firebase, no billing/subscriptions).

- **`core/`**
  - `database/`: Room database (`MtvoxDatabase`) with 11 indexed tables (`installed_apps`, `usage_records`, `usage_daily`, `usage_monthly`, `data_plans`, `plan_alerts`, `firewall_rules`, `network_sessions`, `network_events`, `speed_tests`, `app_settings`) and explicit non-destructive `Migration` registry.
  - `preferences/`: DataStore (`MtvoxPreferences`) for language (AR/EN), theme mode, onboarding state, firewall mode, daily limit, anomaly/network alert toggles, and sync interval.
  - `permissions/`: `PermissionManager` inspecting `PACKAGE_USAGE_STATS`, `POST_NOTIFICATIONS`, `VpnService.prepare`, active VPN conflict (`TRANSPORT_VPN`), and battery optimization exemption.
  - `common/`: `ByteFormatter`, `CycleCalculator`, `LocaleHelper` (runtime RTL/LTR), and `ReportExporter` (native `PdfDocument` + CSV formula-safe export via `FileProvider`).
- **`domain/`**
  - `model/`: Immutable domain models and enums (`NetworkType`, `DataSource`, `FirewallAction`, `FirewallMode`, `PlanCycle`, `AlertType`, `TimeRange`, `UiState`).
  - `usecase/`: `EvaluateSmartAlertsUseCase` (quota 50/80/90/100% + custom CSV thresholds, daily limit, per-app anomaly spikes, network transitions, cycle-scoped deduplication).
- **`data/`**
  - `network/`: `InstalledAppsProvider`, `NetworkStatsCollector`, `TrafficStatsSampler`, `ConnectivityMonitor`, `NetworkDiagnosticsClient`.
  - `repository/`: `UsageRepository`, `DataPlanRepository`, `FirewallRepository`.
- **`service/`**
  - `firewall/`: `FirewallPolicyResolver` (pure testable rules engine) + `MtvoxVpnService` (local-only sinkhole `VpnService`).
  - `monitoring/`: `UsageSyncWorker` (WorkManager periodic task), `AlertNotifier`, `BootCompletedReceiver`.
- **`feature/`**: 12 modular Compose screens (`Splash`, `Onboarding`, `Dashboard`, `App Usage`, `App Details`, `Data Plans`, `Firewall`, `Network Tools`, `Analytics`, `Notifications`, `Permissions`, `Settings`).

## Database Rules
- All queries return `Flow<T>` for reactive Compose rendering.
- Historical usage (`usage_daily`, `usage_monthly`, `data_plans`, `firewall_rules`) is preserved across updates; granular `usage_records` prune after 90 days.
- No subscriptions, licensing, paywalls, or cloud sync modules exist in this phase.
