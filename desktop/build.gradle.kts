plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    alias(libs.plugins.kotlinCompose)
}

kotlin {
    jvmToolchain(17)
    sourceSets.getByName("main") {
        kotlin.srcDir("../shared/src/main/kotlin")
    }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.material)
    implementation(compose.materialIconsExtended)
    implementation(compose.components.resources)
    implementation("org.json:json:20240303")
    implementation(libs.smbj)
    implementation(libs.smbj.rpc)
    testImplementation(libs.junit)
}

val generatedAboutVersionDir = layout.buildDirectory.dir("generated/source/aboutVersions/main")
val generatedAboutMetaDir = layout.buildDirectory.dir("generated/about/main")
val generatedLicenseAssetsDir = layout.buildDirectory.dir("generated/licensesResources/main")
val generatedDesktopConfigDir = layout.buildDirectory.dir("generated/source/desktopConfig/main")

val generateAboutVersions by tasks.registering(Exec::class) {
    group = "build setup"
    description = "Generate About versions and license texts from tools/licenses.toml."
    val headsCapture = try {
        val proc = ProcessBuilder("git", "submodule", "status")
            .directory(rootDir)
            .redirectErrorStream(true)
            .start()
        val out = proc.inputStream.bufferedReader().use { it.readText() }
        proc.waitFor()
        out
    } catch (_: Exception) {
        ""
    }
    inputs.file(rootProject.file("tools/licenses.toml"))
    inputs.file(rootProject.file("tools/generate-about.py"))
    inputs.property("aboutSourceHeads", headsCapture)
    outputs.dir(generatedAboutVersionDir)
    outputs.dir(generatedAboutMetaDir)
    outputs.dir(generatedLicenseAssetsDir)
    commandLine(
        "python3",
        rootProject.file("tools/generate-about.py").absolutePath,
        "--repo", rootDir.absolutePath,
        "--toml", rootProject.file("tools/licenses.toml").absolutePath,
        "--java-out", generatedAboutVersionDir.get().asFile.absolutePath,
        "--meta-out", generatedAboutMetaDir.get().asFile.absolutePath,
        "--assets-out", generatedLicenseAssetsDir.get().asFile.absolutePath
    )
}

tasks.named("compileKotlin") {
    dependsOn(generateAboutVersions)
    dependsOn(generateDesktopBuildConfig)
}

val generateDesktopBuildConfig by tasks.registering {
    group = "build setup"
    description = "Generate DesktopBuildConfig with the shared version and git SHA."
    val shaCapture = try {
        val proc = ProcessBuilder("git", "rev-parse", "--short", "HEAD")
            .directory(rootDir)
            .redirectErrorStream(true)
            .start()
        val out = proc.inputStream.bufferedReader().use { it.readText() }
        proc.waitFor()
        out.trim().ifBlank { "nogit" }
    } catch (_: Exception) {
        "nogit"
    }
    val appVersion = (project.findProperty("siliconplayer.version") as String?)
        ?: error("siliconplayer.version missing from gradle.properties")
    inputs.property("desktopGitSha", shaCapture)
    inputs.property("desktopVersionName", appVersion)
    outputs.dir(generatedDesktopConfigDir)
    doLast {
        val pkgDir = generatedDesktopConfigDir.get().asFile
            .resolve("com/flopster101/siliconplayer/desktop")
        pkgDir.mkdirs()
        pkgDir.resolve("DesktopBuildConfig.java").writeText(
            "package com.flopster101.siliconplayer.desktop;\n" +
                "public final class DesktopBuildConfig {\n" +
                "    private DesktopBuildConfig() {}\n" +
                "    public static final String VERSION_NAME = \"$appVersion\";\n" +
                "    public static final String GIT_SHA = \"$shaCapture\";\n" +
                "}\n"
        )
    }
}

sourceSets.getByName("main") {
    java.srcDir(layout.buildDirectory.dir("generated/source/aboutVersions/main"))
    java.srcDir(generatedDesktopConfigDir)
    resources.srcDir(generatedLicenseAssetsDir)
    // Single copy of the scope/VU fonts shared with Android.
    resources.srcDir(rootProject.file("shared/src/main/res").absolutePath)
}

tasks.named("compileJava") {
    dependsOn(generateAboutVersions)
    dependsOn(generateDesktopBuildConfig)
}

tasks.named("processResources") {
    dependsOn(generateAboutVersions)
}

val portalParentWindowJvmArgs = listOf(
    "--add-opens=java.desktop/java.awt=ALL-UNNAMED",
    "--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED"
)

compose.desktop {
    application {
        mainClass = "com.flopster101.siliconplayer.desktop.MainKt"
        nativeDistributions {
            jvmArgs(*portalParentWindowJvmArgs.toTypedArray())
            targetFormats(
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.AppImage
            )
            packageName = "SiliconPlayer"
            packageVersion = (project.findProperty("siliconplayer.version") as String?) ?: error("siliconplayer.version missing from gradle.properties")
            linux {
                iconFile.set(project.file("packaging/SiliconPlayer.png"))
            }
            buildTypes {
                release {
                    proguard {
                        // Default 7.2.2 cannot read the Java 21 runtime (class 65).
                        version.set("7.4.2")
                        // Shrink only: optimization passes cost minutes on this tree.
                        optimize.set(false)
                        configurationFiles.from("siliconplayer-desktop.pro")
                    }
                }
            }
        }
    }
}

val nativeBuildDir = layout.buildDirectory.dir("native")

val rustNativeDir = layout.buildDirectory.dir("rustNative")
val buildRustCoreHost by tasks.registering(Exec::class) {
    group = "build setup"
    description = "Build the Rust silicon_core library for the desktop host."
    val script = rootProject.file("rust/build.sh")
    val outDir = rustNativeDir.get().asFile
    inputs.dir(rootProject.file("rust/crates"))
    inputs.file(rootProject.file("rust/Cargo.toml"))
    inputs.file(rootProject.file("rust/Cargo.lock"))
    inputs.file(rootProject.file("rust-toolchain.toml"))
    inputs.file(script)
    outputs.dir(outDir)
    workingDir = rootProject.projectDir
    commandLine(script.absolutePath, "host", outDir.absolutePath)
}

val configureDesktopNative by tasks.registering(Exec::class) {
    val srcDir = file("src/native")
    inputs.dir(srcDir)
    inputs.dir(file("../external/chipgoodizer"))
    outputs.file(nativeBuildDir.get().file("Makefile"))

    workingDir = rootDir
    commandLine(
        "cmake",
        "-B", nativeBuildDir.get().asFile.absolutePath,
        "-S", srcDir.absolutePath
    )
}

val buildDesktopNative by tasks.registering(Exec::class) {
    dependsOn(configureDesktopNative)
    val nativeDir = nativeBuildDir.get().asFile
    inputs.dir(file("src/native"))
    inputs.dir(file("../app/src/main/cpp"))
    inputs.dir(file("../external/chipgoodizer"))
    inputs.dir(file("../external/silicon/silicon_vis"))
    outputs.file(nativeDir.resolve("libsiliconplayer_desktop.so"))

    workingDir = rootDir
    commandLine(
        "cmake",
        "--build", nativeDir.absolutePath,
        "-j"
    )
}

// Packaged distributables run outside the repo, so the engine .so, decoder
// plugins, their prebuilt deps and uadecore ride inside lib/app (already on
// java.library.path); $ORIGIN RUNPATH resolves everything co-located.
fun registerDesktopNativesCopy(name: String, appDir: Provider<Directory>) {
    tasks.register<Copy>(name) {
        dependsOn(buildDesktopNative)
        dependsOn(buildRustCoreHost)
        from(nativeBuildDir.get().asFile) { include("*.so") }
        from(rustNativeDir.get().asFile) { include("libsilicon_core.so") }
        from(nativeBuildDir.get().asFile.resolve("silicon_vis")) { include("*.so") }
        from(file("prebuilt/x86_64/lib")) { include("*.so*") }
        from(file("prebuilt/x86_64/lib/uade")) { include("uadecore"); into("uade") }
        from(file("prebuilt/x86_64/share/uade")) { into("uade") }
        into(appDir)
    }
}

registerDesktopNativesCopy(
    "copyDesktopNativesToDistributable",
    layout.buildDirectory.dir("compose/binaries/main/app/SiliconPlayer/lib/app")
)
registerDesktopNativesCopy(
    "copyDesktopNativesToReleaseDistributable",
    layout.buildDirectory.dir("compose/binaries/main-release/app/SiliconPlayer/lib/app")
)

// The compose plugin registers its distributable tasks late.
afterEvaluate {
    tasks.findByName("createDistributable")?.finalizedBy("copyDesktopNativesToDistributable")
    tasks.findByName("createReleaseDistributable")?.finalizedBy("copyDesktopNativesToReleaseDistributable")
    tasks.findByName("runDistributable")?.dependsOn("copyDesktopNativesToDistributable")
    tasks.findByName("runReleaseDistributable")?.dependsOn("copyDesktopNativesToReleaseDistributable")
    // Packagers run their own jpackage pass into the same dir, so the copy
    // runs after them, not before.
    listOf(
        "packageDeb" to "copyDesktopNativesToDistributable",
        "packageAppImage" to "copyDesktopNativesToDistributable",
        "packageDistributionForCurrentOS" to "copyDesktopNativesToDistributable",
        "packageReleaseDeb" to "copyDesktopNativesToReleaseDistributable",
        "packageReleaseAppImage" to "copyDesktopNativesToReleaseDistributable",
        "packageReleaseDistributionForCurrentOS" to "copyDesktopNativesToReleaseDistributable"
    ).forEach { (packager, producer) -> tasks.findByName(packager)?.finalizedBy(producer) }
}

fun configureNativePaths(task: JavaForkOptions) {
    val nativeDir = nativeBuildDir.get().asFile
    val rustDir = rustNativeDir.get().asFile
    val prebuiltLibDir = file("prebuilt/x86_64/lib")
    val combinedPath = "${nativeDir.absolutePath}:${rustDir.absolutePath}:${prebuiltLibDir.absolutePath}"
    task.systemProperty("java.library.path", combinedPath)
    val currentLd = System.getenv("LD_LIBRARY_PATH") ?: ""
    task.environment(
        "LD_LIBRARY_PATH",
        if (currentLd.isNotEmpty()) "$combinedPath:$currentLd" else combinedPath
    )
}

tasks.withType<JavaExec>().configureEach {
    dependsOn(buildDesktopNative)
    dependsOn(buildRustCoreHost)
    configureNativePaths(this)
    jvmArgs(portalParentWindowJvmArgs)
}

tasks.withType<Test>().configureEach {
    jvmArgs(portalParentWindowJvmArgs)
}

tasks.register<JavaExec>("exportVideo") {
    group = "application"
    description = "Export a local song as a video using desktop visualization rendering."
    classpath = sourceSets.getByName("main").runtimeClasspath
    mainClass.set("com.flopster101.siliconplayer.desktop.VideoExportKt")
    val exportArguments = listOf(
        "song", "output", "fps", "width", "height", "bitrate", "duration",
        "visualizer", "antialias", "trigger", "backend",
        "container", "vcodec", "audioCodec", "audioBitrate", "metadata", "useGain", "useEffects",
        "ffmpeg", "loopType", "repeats", "loopDuration", "fadeMs", "fadeCurve", "fadePlacement",
        "fadeVideo"
    )
        .flatMap { name ->
            (project.findProperty(name) as? String)?.let { listOf("--$name", it) } ?: emptyList()
        }
    val force = (project.findProperty("force") as? String)?.let { raw ->
        require(raw == "true" || raw == "false") { "-Pforce must be true or false." }
        if (raw == "true") listOf("--force") else emptyList()
    }.orEmpty()
    args(exportArguments + force)
}

tasks.register<JavaExec>("exportAudio") {
    group = "application"
    description = "Export a local song as stereo WAV using stored decoder and audio-effect settings."
    classpath = sourceSets.getByName("main").runtimeClasspath
    mainClass.set("com.flopster101.siliconplayer.desktop.AudioExportKt")
    val exportArguments = listOf(
        "input", "output", "subtune", "sampleRate", "sampleFormat", "duration",
        "unknownDuration", "fadeMs", "fadeCurve", "fadeAll", "repeatCount", "loopType", "loopDuration", "repeatMode", "fadePlacement",
        "useGain",
        "useEffects", "ffmpeg", "ffmpegArgs", "container", "codec", "bitrate",
        "title", "artist", "album", "composer", "genre", "date", "copyright", "comment"
    )
        .flatMap { name ->
            (project.findProperty(name) as? String)?.let { listOf("--$name", it) } ?: emptyList()
        }
    val force = (project.findProperty("force") as? String)?.let { raw ->
        require(raw == "true" || raw == "false") { "-Pforce must be true or false." }
        if (raw == "true") listOf("--force") else emptyList()
    }.orEmpty()
    args(exportArguments + force)
}

val desktopNativeTest by tasks.registering(Exec::class) {
    group = "verification"
    description = "Run the native desktop regression tests."
    dependsOn(buildDesktopNative)
    val nativeDir = nativeBuildDir.get().asFile
    outputs.upToDateWhen { false }

    workingDir = nativeDir
    commandLine("ctest", "--output-on-failure")
}

tasks.withType<Test>().configureEach {
    dependsOn(buildDesktopNative)
    dependsOn(buildRustCoreHost)
    dependsOn(desktopNativeTest)
    configureNativePaths(this)
}
