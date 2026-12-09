# NOVA Productivity

NOVA Productivity is a local-first Android control center. Version 0.7.1 improves the Charging Optimizer with a quick charging-condition check, live Battery Saver status and clearer charging diagnostics.

## Version 0.5.0 — Control Center redesign and Study Hub search

- Redesigned Home dashboard with a premium hero panel, quick-launch tiles, task and goal metrics, money overview, and on-device privacy/storage indicators.
- Updated NOVA app-bar branding and navigation styling.
- Study Hub now remembers recent searches on the phone.
- Search filters include education level, subject, English/Hindi language, result type, balanced/exact phrase matching, and PDF sorting.
- PDF discovery uses the public Internet Archive search API with popularity ordering and paginated results.
- Open text references can be discovered from Wikipedia, Wikibooks and Wikisource in English or Hindi.
- Download PDFs through Android Download Manager into the phone's Downloads folder.
- Save quick revision extracts, longer source extracts and personal notes in NOVA's offline library.
- Topic-search shortcuts for NCERT, DIKSHA, SWAYAM and OpenStax.
- No API key, subscription or NOVA account is required for the built-in search and note library.

## Existing Life OS features

- Five-area navigation: Home, Life, Money, Control and More.
- Tasks, goals, daily habits, ready-made routines, universal local search and a local activity timeline.
- Manual income/expense tracking and monthly totals.
- Existing on-device HTTP CONNECT and SOCKS5 proxy bound to 127.0.0.1:8787.
- Built-in browser with bundled offline ad/tracker domain blocklist.
- Optional NOVA Shield DNS ad/tracker filtering for apps that use Android system DNS, activated only after the user approves Android VPN permission.
- Charging Assistant with battery level/status, temperature, voltage, current and battery-side power estimate when exposed by the device.
- Quick charging-condition diagnosis using temperature, charge level, plug state, screen state and Android Battery Saver status.
- Shortcuts to Android Battery Saver and battery settings; NOVA refreshes system readings after the user returns.
- Configurable in-app charge threshold alert while the Charging Optimizer screen is open.
- Quick notes, secure random password generator, SHA-256 hash tool, calculator and common unit conversions.
- Local-first SharedPreferences storage for Life OS and Study Hub metadata.

## Important limitations

- Study Hub searches the Internet Archive and Wikimedia project APIs; it cannot search every website or guarantee syllabus alignment.
- Search-result availability and download rights vary by publisher. Open each source item page and check its licence/copyright terms before reusing or sharing a file.
- Quick and detailed revision notes are source-based extracts, not AI-generated or syllabus-complete chapters.
- NCERT, DIKSHA, SWAYAM and OpenStax shortcuts open topic searches on their websites; the provider controls the content and download availability.
- Downloaded PDFs are stored by Android Download Manager in the phone's Downloads folder. Removing a PDF from NOVA's library also removes its associated Download Manager entry.
- The local HTTP/SOCKS5 proxy is not a VPN. NOVA Shield uses an opt-in Android VpnService with a route for its synthetic DNS address only; normal app traffic is not routed through NOVA. DNS lookups that use the system resolver are checked against the bundled blocklist. Apps using hard-coded IPs, their own DoH/DoT clients, or unsupported IPv6 DNS paths can bypass it. NOVA currently handles UDP DNS, not TCP DNS fallback; unusually large DNS answers may fail while the filter is active. DNS questions that are not blocked are forwarded to Cloudflare 1.1.1.1 over unencrypted UDP DNS. Stop NOVA Shield to restore the phone’s previous DNS configuration.
- Charging telemetry depends on hardware support; current and wattage are battery-side estimates, not direct adapter-output measurements. The displayed values cannot verify that a proprietary charging protocol is active. NOVA can diagnose conditions and open Android battery settings, but it cannot enable Dart/VOOC charging, raise the adapter wattage, change charging current, silently switch Battery Saver, or override thermal protection. The phone's charging controller manages the supported fast-charge protocol. Charge alerts are in-app only while the Charging Optimizer screen is open.
- Money records are manual and are not bank-synced. NOVA does not make payments.
- Routines are checklists, not automated Android actions. Full device automation, encrypted vault, local web server, device bridge, backup/restore and advanced DNS firewall are future modules.
- Android permissions and operating-system restrictions determine which device controls a third-party app can provide.

## Build

Every push to main triggers the Android GitHub Actions build. After a successful run, open Actions, select the latest Android APK build, then download the NOVA-Productivity-debug-apk artifact.

Project package: com.nova.productivity  
Minimum Android: 8.0 (API 26)  
Target / compile SDK: 35  
Version: 0.7.1
