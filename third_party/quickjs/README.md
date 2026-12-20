# QuickJS Kotlin bridge

The Kotlin sources in `core/quickjs` come from the published
`io.github.dokar3:quickjs-kt-android:1.0.18` source archive. They are recompiled
with Kotlin 2.0.21 and coroutines 1.9.0. Kotlin atomic access is adapted to
Java AtomicBoolean without changing JNI signatures. Upstream consumer rules
are retained in core/quickjs/consumer-rules.pro. The Gradle module extracts JNI libraries
from the matching 1.0.18 AAR; it never uses that artifact's Kotlin 2.4 classes.

Source archive SHA-256: `99cdbb15e6bd8358f0e8b8898cd2deb169e115f456d35ea41d2f1750dc39a401`.

This retains the native interruption, timeout and memory limit APIs missing
from Kotlin-2.0-compatible early runtime releases.

Upstream: https://github.com/dokar3/quickjs-kt (Apache-2.0).
QuickJS engine: https://bellard.org/quickjs/ (MIT).
