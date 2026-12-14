# Microsoft runtime components

The bundled Eclipse Temurin OpenJDK runtime contains Microsoft redistributable
files that are not part of OpenJDK and are not covered by the GPL or the
Apache License:

- Visual C++ runtime: `msvcp140.dll`, `vcruntime140.dll`, `vcruntime140_1.dll`
- Universal C Runtime: `ucrtbase.dll`
- Windows API set forwarders: `api-ms-win-*.dll`

These files are redistributed under the Microsoft terms for the Visual C++
Redistributable and the Windows SDK. See:

- https://learn.microsoft.com/visualstudio/releases/2022/redistribution
- https://learn.microsoft.com/cpp/windows/latest-supported-vc-redist

They are included unchanged in the runtime image created by `jlink`.
