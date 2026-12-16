# Third-party notices

RadioTrail is licensed under the Apache License 2.0 (see [LICENSE](LICENSE)).
This file lists the third-party components that are part of the source
repository or of the Windows packages built from it.

The Windows application ships its own Java runtime and bundles the
dependencies below. The build tools (Maven, WiX, the test libraries) are not
part of the distributed application.

## Bundled at runtime

| Component | Version | License | Notices and source |
|---|---|---|---|
| Eclipse Temurin OpenJDK runtime | 25.x – exact version in `runtime/release` (`JAVA_VERSION`) | GPL v2 with Classpath Exception | Complete notices: [`licenses/openjdk/`](licenses/openjdk/) (copied from `runtime/legal/` at build time; for example `java.base/LICENSE`, `ADDITIONAL_LICENSE_INFO`, `ASSEMBLY_EXCEPTION` and the `*.md` third-party notices). Used unmodified. Source offer: [licenses/SOURCE-OFFER.md](licenses/SOURCE-OFFER.md). Upstream: https://github.com/openjdk/jdk |
| OpenJFX JavaFX – `javafx.base`, `javafx.graphics`, `javafx.controls`, `javafx.fxml`, `javafx.media`, `javafx.web`, `jdk.jsobject` | 27.0.1.1 | GPL v2 with Classpath Exception | Complete notices: [`licenses/javafx/`](licenses/javafx/) – includes `LICENSE`, `ADDITIONAL_LICENSE_INFO`, `ASSEMBLY_EXCEPTION` and the notices for bundled components: WebKit (`webkit.md`), ICU (`icu_web.md`), libxml2, libxslt, GStreamer, GLib, libffi, DirectShow, Mesa 3D, libjpeg and PipeWire. Used unmodified. Source offer: [licenses/SOURCE-OFFER.md](licenses/SOURCE-OFFER.md). Upstream: https://github.com/openjdk/jfx |
| JNA (`jna-jpms`, `jna-platform-jpms`) | 5.19.1 | Apache License 2.0 **or** LGPL 2.1-or-later (dual) – RadioTrail uses the Apache 2.0 option | [`licenses/jna/LICENSE`](licenses/jna/LICENSE), [`AL2.0`](licenses/jna/AL2.0), [`LGPL2.1`](licenses/jna/LGPL2.1) and [`NOTICE`](licenses/jna/NOTICE) for bundled libffi. Upstream: https://github.com/java-native-access/jna |
| Leaflet (JavaScript, CSS, marker images) | 1.9.4 | BSD 2-Clause | Full text: [`licenses/leaflet/LICENSE.txt`](licenses/leaflet/LICENSE.txt). Upstream: https://leafletjs.com |
| `world.js` (world-atlas code and Natural Earth data) | derived from Natural Earth | ISC (code) / public domain (data) | [`licenses/leaflet/WORLD-ATLAS-LICENSE.txt`](licenses/leaflet/WORLD-ATLAS-LICENSE.txt) and [`licenses/leaflet/NATURAL-EARTH.md`](licenses/leaflet/NATURAL-EARTH.md) |
| `oui.txt` (MAC address manufacturers, from `oui-data`; original data: IEEE Registration Authority) | 2.1.79 | BSD 2-Clause | Reduced to manufacturer names and prefixes. Full text: [`licenses/oui-data/LICENSE`](licenses/oui-data/LICENSE). Upstream: https://github.com/silverwind/oui-data |
| `RadioTrail.ico` | project asset | Apache License 2.0 | Part of the RadioTrail project, unless a separate icon source is noted in the repository. |
| Microsoft Visual C++ Redistributable and Universal C Runtime files (`msvcp140.dll`, `vcruntime140.dll`, `vcruntime140_1.dll`, `ucrtbase.dll`, `api-ms-win-*.dll`) | as shipped in the OpenJDK runtime | Microsoft redistributable terms | These files come with the Eclipse Temurin runtime. They are not covered by the Apache or GPL licenses above. See [`licenses/windows-runtime/README.md`](licenses/windows-runtime/README.md) and the Microsoft Visual Studio redistributable terms: https://learn.microsoft.com/visualstudio/releases/2022/redistribution |

The full license texts in [`licenses/`](licenses/), [LICENSE](LICENSE),
[NOTICE](NOTICE), this file and [licenses/SOURCE-OFFER.md](licenses/SOURCE-OFFER.md)
are copied next to `RadioTrail.exe` in the portable ZIP and in the installed
application.

The GPL v2 covers the OpenJDK runtime and JavaFX modules. The Classpath
Exception permits linking them with the Apache-2.0-licensed RadioTrail code.
The complete corresponding source code is offered in
[`licenses/SOURCE-OFFER.md`](licenses/SOURCE-OFFER.md).

## Network services

These services are contacted at runtime but are not bundled:

| Service | Purpose | Terms |
|---|---|---|
| Microsoft location service (Windows Location API) | Wi-Fi based positioning | Windows and Microsoft privacy terms apply; see *Privacy & security > Location* in Windows. |
| Esri World Street Map (`server.arcgisonline.com`) | Online map tiles | Esri terms of use apply; attribution is shown on the map: "Tiles © Esri — Esri, HERE, Garmin, © OpenStreetMap contributors". |
| Local NTP/SNTP clients | Optional time service | Operated by the user; the server is off by default. |

## Build and test only

These components are not part of the distributed application:

| Component | Version | License |
|---|---|---|
| JUnit Jupiter | 6.1.3 | Eclipse Public License 2.0 |
| JaCoCo (coverage) | 0.8.16 | Eclipse Public License 2.0 |
| SpotBugs (static analysis) | 4.10.5 | GNU Lesser General Public License 2.1 |
| CycloneDX Maven plugin (SBOM) | 2.9.3 | Apache License 2.0 |
| Maven Wrapper | 3.3.4 (Maven 3.9.16) | Apache License 2.0 |
| WiX Toolset (installer builds) | 3.14 | Microsoft Reciprocal License (MS-RL) |

If you redistribute RadioTrail, keep this file, the [NOTICE](NOTICE),
[LICENSE](LICENSE), the [`licenses/`](licenses/) directory and the source
offer together with the application.
