plugins {
    id("world.phantasmal.js")
}

val serializationVersion: String by project.extra
val assemblyWorkerResources = layout.buildDirectory.dir("generated/assemblyWorkerResources")

kotlin {
    js {
        browser {
            commonWebpackConfig {
                cssSupport { enabled.set(true) }
            }
            runTask {
                devServerProperty.set(
                    devServerProperty.get().copy(
                        open = false,
                        port = 1623,
                    )
                )
            }
        }
        binaries.executable()
    }

    sourceSets {
        getByName("jsMain") {
            resources.srcDir(assemblyWorkerResources)

            dependencies {
                implementation(kotlin("reflect"))
                implementation(project(":psolib"))
                implementation(project(":webui"))
                implementation(project(":web:shared"))

                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:$serializationVersion")
                implementation(npm("golden-layout", "^1.5.9"))
                implementation(npm("monaco-editor", "0.26.1"))
                implementation(npm("three", "0.186.1"))
                implementation(npm("three-pathfinding", "1.3.0"))
                implementation(npm("javascript-lp-solver", "0.4.17"))
                implementation(npm("jszip", "^3.10.1"))

                implementation(devNpm("file-loader", "^6.2.0"))
                implementation(devNpm("monaco-editor-webpack-plugin", "4.1.1"))
                implementation(devNpm("compression-webpack-plugin", "^10.0.0"))
                implementation(devNpm("html-webpack-plugin", "^5.6.0"))
            }
        }

        getByName("jsTest") {
            dependencies {
                implementation(project(":test-utils"))
            }
        }
    }
}

val copyAssemblyWorkerJsTask = tasks.register<Copy>("copyAssemblyWorkerJs") {
    dependsOn(":web:assembly-worker:jsBrowserDistribution")

    val workerDist =
        project(":web:assembly-worker").layout.buildDirectory.get().asFile.resolve("dist/js/productionExecutable")

    from(workerDist.resolve("assembly-worker.js"), workerDist.resolve("assembly-worker.js.map"))
    into(assemblyWorkerResources)
}

// TODO: Figure out how to make this work with --continuous.
tasks.named("jsProcessResources").configure { dependsOn(copyAssemblyWorkerJsTask) }

// A large corpus used to overflow Gradle's browser test event stream: the task could report
// success without writing this test's XML, even when its final assertion failed.
tasks.named("jsBrowserTest").configure {
    if (System.getenv("PSO_QUEST_LIBRARY") != null) {
        doLast {
            val result = layout.buildDirectory.file(
                "test-results/jsBrowserTest/TEST-jsBrowserTest.world.phantasmal.web.questEditor.stores.QuestCorpusEditorRoundTripTests.xml"
            ).get().asFile
            check(result.isFile && Regex("\\btests=\"1\"").containsMatchIn(result.readText())) {
                "Editor corpus test did not report exactly one test in $result"
            }
        }
    }
}

tasks.register<Copy>("generateAssets") {
    dependsOn(":web:assets-generation:generateAssets")

    from("assets-generation/build/generatedAssets")
    into("src/jsMain/resources/assets")
}
