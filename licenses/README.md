# Bundled license texts and notices

RadioTrail itself is licensed under the Apache License 2.0 (see the
[LICENSE](../LICENSE) file in the project root). The package also contains the
following third-party components; their complete license texts and notices are
kept here.

| Directory / file | Component |
|---|---|
| [`javafx/`](javafx/) | JavaFX 27.0.1.1 – GPL v2 with Classpath Exception, including the notices of bundled components (WebKit, ICU, libxml2, libxslt, GStreamer, GLib, libffi, DirectShow, Mesa 3D, libjpeg, PipeWire) |
| [`jna/`](jna/) | JNA 5.19.1 – Apache 2.0 OR LGPL 2.1, plus the `NOTICE` for bundled libffi |
| [`leaflet/`](leaflet/) | Leaflet 1.9.4 – BSD 2-Clause; `world.js` – ISC; Natural Earth data – public domain |
| [`oui-data/`](oui-data/) | oui-data 2.1.79 (MAC address manufacturers) – BSD 2-Clause |
| [`openjdk/README.md`](openjdk/README.md) | Complete OpenJDK/Temurin notices (also copied into `licenses/openjdk/` at build time) |
| [`windows-runtime/README.md`](windows-runtime/README.md) | Microsoft Visual C++/UCRT/API-set files shipped with the runtime |
| [`SOURCE-OFFER.md`](SOURCE-OFFER.md) | Written offer for the source code of the GPL/LGPL-licensed runtime components |

The Apache License 2.0 text (also used for JNA's Apache option) is the
project's [LICENSE](../LICENSE). The [NOTICE](../NOTICE) and
[THIRD-PARTY-NOTICES.md](../THIRD-PARTY-NOTICES.md) files complete the
attribution.

The Windows packages copy this directory next to `RadioTrail.exe`, together
with `LICENSE`, `NOTICE` and `THIRD-PARTY-NOTICES.md`. The OpenJDK notices stay
in the `runtime/legal/` directory of the bundled runtime.
