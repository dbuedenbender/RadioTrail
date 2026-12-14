# OpenJDK runtime notices

The Windows packages ship a Java runtime image created with `jlink` from
Eclipse Temurin OpenJDK. Its complete license and third-party notices are part
of the runtime image and are also copied into this directory by the build:

```
runtime/legal/<module>/LICENSE
runtime/legal/<module>/ADDITIONAL_LICENSE_INFO
runtime/legal/<module>/ASSEMBLY_EXCEPTION
runtime/legal/<module>/*.md
```

For example, `java.base/` contains the GPL v2 license, the Classpath Exception
and notices for ICU, zlib, CLDR, Unicode, public suffix and other components
included in `java.base`.

The exact runtime version is recorded in `runtime/release` (`JAVA_VERSION=...`).
The corresponding source code offer is in [`SOURCE-OFFER.md`](../SOURCE-OFFER.md).
