# Phantasmal World

Phantasmal World is a collection of software for Phantasy Star Online.
The [web application](https://www.phantasmal.world/) has a model viewer, quest editor and hunt
optimizer. There is also a work-in-progress [PSO server](psoserv/README.md).

## Developers

Phantasmal World is written in [Kotlin](https://kotlinlang.org/) and uses
the [Gradle](https://gradle.org/) build tool. Much of the code
is [multiplatform](https://kotlinlang.org/docs/multiplatform.html) and reusable as a library.

<a href="https://github.com/warmonipa/phantasmal-world/actions?query=workflow%3ATests">
<img alt="Tests status" src="https://github.com/warmonipa/phantasmal-world/workflows/Tests/badge.svg">
</a>

<a href="https://github.com/warmonipa/phantasmal-world/actions?query=workflow%3ADeploy">
<img alt="Deploy status" src="https://github.com/warmonipa/phantasmal-world/workflows/Deploy/badge.svg">
</a>

### Getting Started

1. Install Java 17 ([Temurin](https://adoptium.net/temurin/releases/?version=17&package=jdk) is
   recommended)
2. Ensure the JAVA_HOME environment variable is set to JDK's location

Then, for the web application:

1. `cd` to the project directory
2. Launch webpack server on [http://localhost:1623/](http://localhost:1623/)
   with `./gradlew :web:jsBrowserDevelopmentRun --continuous`
3. [web/src/jsMain/kotlin/world/phantasmal/web/Main.kt](web/src/jsMain/kotlin/world/phantasmal/web/Main.kt)
   is the application's entry point

For the PSO server:

1. `cd` to the project directory
2. Start the server with `./gradlew :psoserv:run`
3. [psoserv/src/main/kotlin/world/phantasmal/psoserv/Main.kt](psoserv/src/main/kotlin/world/phantasmal/psoserv/Main.kt)
   is the server's entry point

[IntelliJ IDEA](https://www.jetbrains.com/idea/download/) is recommended for development. IntelliJ
setup:

1. Use Ctrl-Alt-Shift-S to open the Project Structure window and select a JDK (you can let IntelliJ
   download a JDK if you don't have a compatible one installed)
2. Configure the Gradle run task for the web application:
    1. In the Gradle window, find and right click `web`'s `jsBrowserDevelopmentRun` task
    2. Click "Modify Run Configuration..."
    3. Add `--continuous` to the arguments field
    4. Click OK
    5. You can now start the webpack server from the main toolbar

### Exploring the Code Base

The code base is divided into ten Gradle subprojects. The web application runs in the browser,
with script analysis in a Web Worker. `psoserv` is a separate JVM PSO TCP server/proxy, not an HTTP
backend for the web application. The shared libraries support both applications; asset generation
is a build-time tool.

Reverse-engineering reference documentation:

- [Quest VM NPC opcodes (V2, V3, and V4)](psolib/QUEST_VM_NPC_OPCODES.md)
- [Obj Room ID parameters and authoring](psolib/QUEST_OBJECT_ROOM_ID.md)

#### core

Core contains the basic utilities that all other subprojects directly or indirectly depend on.

#### psolib

Psolib contains PSO file format parsers, compression/decompression code, a PSO script
assembler/disassembler and a work-in-progress script engine/VM. It also has a model of the PSO
scripting bytecode and data flow analysis for it. This subproject can be used as a library in other
projects.

Binary cursors enforce the bounds of their own view, including nested views, independently of the
backing buffer's capacity. Reads cannot escape that view. `BufferCursor` can grow its backing
buffer for writes; `ArrayBufferCursor` remains bounded by its fixed backing `ArrayBuffer`.
Keep read-boundary checks aligned across the common and JS implementations.

Model, texture, and archive formats are read-only; psolib has no writers for them and does not
convert between model formats:

| Format | Read | Write | Notes |
| --- | --- | --- | --- |
| NJ (DC/PC/BB, big-endian GC NJ, NJ inside REL) | Yes | No | Weighted vertices are combined per polygon draw. |
| XJ (Xbox/BB) | Yes | No | |
| GJ (GC Ginja) | Yes | No | Parsed into the same structures as XJ. |
| XVM/XVR (PC/BB textures) | Yes | No | |
| GVM/GVR (GC textures) | Yes | No | Only the pixel formats used by the shipped object assets. |
| NJM motions | Yes | No | The editor uses frame 0 as a static pose. |
| BML, AFS, GSL, IFF, REL | Yes | No | Archive and container formats. |
| Area render and collision geometry | Yes | No | |
| Quest BIN/DAT/QST | Yes | Yes | Byte-for-byte round trip. |

Converting between NJ, XJ, and GJ is outside this repository. Doing it here would require NJ, XJ,
and GJ writers in psolib.

The quest loader accepts DC, PC, GC, Xbox, and Blue Burst QST containers, including encrypted
download quests. Xbox uses the V3 BIN/DAT layout. QST writes emit online `0x13` or download
`0xA7` chunks with a declared size of `0x0418` (DC/PC/GC/Xbox) or `0x041C` (BB). BB chunks
occupy `0x0420` bytes including four alignment bytes. When writing a quest, a transfer payload that is an
exact multiple of 1024 bytes gets one trailing zero byte when the payload is PRS or encrypted DLQ,
which gives clients a short final chunk; the decoder stops before that byte. Raw online
BIN/DAT files keep their exact size, including trailing zeros. They can be parsed for local
editing, but GC and BB online clients expect PRS and cannot load a raw QST. The parser checks
chunk commands and sizes; lenient parsing reports malformed values as warnings. Strict mode also
accepts BB's observed `0x0420` size declaration with a warning.

#### cell

A full-fledged multiplatform implementation of the observer pattern.

#### test-utils

Test utilities used by the other subprojects.

#### [web](web/README.md)

The actual Phantasmal World web application.

Its nested subprojects are `web:assembly-worker` (script analysis), `web:shared` (shared messages
and data), and `web:assets-generation` (JVM asset generation and golden checks). Their ownership
boundaries are documented in the [web README](web/README.md). What the 3D renderer reproduces from
PSO, what it deliberately leaves out, and what keeps its output stable on three.js r186 are tracked
in [docs/rendering-fidelity.md](docs/rendering-fidelity.md).

#### webui

Web GUI toolkit used by Phantasmal World.

#### [psoserv](psoserv/README.md)

Work-in-progress PSO server and PSO proxy supporting PC and BB protocol formats.

### Unit Tests

Run the unit tests with `./gradlew check`. JS tests are run with Karma and Mocha, JVM tests with
Junit 5. Tests can also be run per project with e.g. `./gradlew :psolib:check`. The web project's
Mocha timeout is raised to 60 seconds in `web/karma.config.d/mocha-timeout.js` because some async
tests load and render many assets in sequence. psolib's `psolib/karma.config.d/karma.config.js`
raises Karma's ping and disconnect timeouts to 60 seconds, because some psolib tests keep the
browser's event loop busy while CI is compiling other modules, which the default 5-second ping
timeout reports as a lost browser.

Async tests must return the result of `testAsync`, e.g. `fun foo() = testAsync { ... }`. On Kotlin/JS
it is the promise Mocha waits for; calling `testAsync` inside a block body discards it, so the test
passes before its assertions run and can disturb the leak tracking of later tests.

Before handing off changes, run `./gradlew check :web:jsBrowserDistribution` to validate all
projects, generated-asset golden checks, and the production bundles together. When filtering
Kotlin/JS tests, use a matching wildcard such as `--tests '*AsmDocumentTests*'` and confirm that
the XML reports under each project's `build/test-results` contain the intended cases; a successful
task with zero matching tests is not validation.

Optional slow checks run against a local quest library and are skipped when it is not configured:

- DAT round trip: `PSO_QUEST_LIBRARY=<library> ./gradlew :psolib:jvmTest --tests '*DatCorpusRoundTripTests*' --rerun`
  opens and saves every quest's DAT (also simulating the editor's load-time rotation write) and
  asserts byte-identical output. `DAT_ROUNDTRIP_REPORT=<file.tsv>` writes a per-file report that can
  be diffed between runs.
- BIN round trip: `PSO_QUEST_LIBRARY=<library> ./gradlew :psolib:jvmTest --tests '*BinCorpusRoundTripTests*' --rerun`
  opens every quest and writes its BIN back, asserting byte-identical output.
  `BIN_ROUNDTRIP_REPORT=<file.tsv>` writes a per-file report; `BIN_ROUNDTRIP_ASM=<file>` also
  disassembles and reassembles each script and writes the differences; `BIN_ROUNDTRIP_DUMP=<dir>`
  saves the original and rewritten BIN of each mismatch.
- Editor-layer round trip: `PSO_QUEST_LIBRARY=<library> ./gradlew :web:jsBrowserTest --tests '*QuestCorpusEditorRoundTripTests*' --rerun`
  loads quests through the editor model and saves them back. Narrow the set with
  `PSO_QUEST_LIBRARY_FILTER=<regex>` (e.g. `'^EP4/'`); `PSO_QUEST_LIBRARY_PROGRESS=<file>` appends
  one line per quest, so a stall is the last line.

The entity property snapshot (`psolib/src/jvmTest/resources/entity-prop-snapshot.tsv`) pins every
object and NPC parameter name and description. After an intentional label change, regenerate it with
`UPDATE_PROP_SNAPSHOT=1 ./gradlew :psolib:jvmTest --tests '*EntityPropSnapshotTests*' --rerun`.

Regression coverage includes document/save/undo state, asynchronous loader and worker ownership,
binary cursor boundaries on JVM and JS, and proxy framing/lifecycle with loopback sockets.
Browser tests use controlled file-system boundaries and rendering doubles where appropriate;
real file-picker permissions, WebGL pixel output, and real PSO client/server compatibility require
separate integration checks. Test counts include executions on multiple platforms and do not
measure line or branch coverage.

Shared JVM dependency versions are maintained in
[`common.gradle.kts`](buildSrc/src/main/kotlin/world/phantasmal/common.gradle.kts). Check resolved
logging dependencies with `./gradlew :psoserv:dependencyInsight --dependency log4j-core
--configuration runtimeClasspath` when changing them.

### Code Style and Formatting

The Kotlin [coding conventions](https://kotlinlang.org/docs/coding-conventions.html) are used.

### Production Builds

#### Web Application

Create an optimized production build with `./gradlew :web:jsBrowserDistribution`.

Production deployment is performed by manually running the `Deploy` GitHub Actions workflow. The
workflow builds and deploys the selected branch or Git ref to the `gh-pages` branch, so verify the
selected ref before dispatching it.
The `Tests` workflow validates pushes and pull requests targeting `master`; it does not deploy.
Other branches rely on local validation unless the workflow configuration is changed.

#### PSO Server

Create a native production build with `./gradlew :psoserv:nativeBuild`. Cross-compilation is not
possible, this command has to be run on each platform.

Box drop directive encoding and the quest editor controls are documented in
[Box item definitions](psolib/QUEST_BOX_ITEM_DEFINITIONS.md).
