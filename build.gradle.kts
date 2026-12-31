import java.io.File
import java.net.URI

plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
}

val sherpaVersion = "2.0.4"
val modelArchive = "sherpa-onnx-streaming-zipformer-ar_en_id_ja_ru_th_vi_zh-2025-02-10"
val thirdParty = layout.projectDirectory.dir("third_party")
val downloads = thirdParty.dir("downloads")
val modelsDir = layout.projectDirectory.dir("models/asr")

fun fetch(url: String, target: File) {
    if (target.isFile && target.length() > 0L) return
    logger.lifecycle("Downloading $url")
    target.parentFile.mkdirs()
    val part = File(target.path + ".part")
    URI(url).toURL().openStream().use { input -> part.outputStream().use { out -> input.copyTo(out) } }
    if (!part.renameTo(target)) throw GradleException("Cannot move ${part.path} to ${target.path}")
}

fun runTool(vararg cmd: String, dir: File) {
    val p = ProcessBuilder(*cmd).directory(dir).redirectErrorStream(true).start()
    val output = p.inputStream.bufferedReader().readText()
    if (p.waitFor() != 0) throw GradleException("Command failed: ${cmd.joinToString(" ")}\n$output")
}

tasks.register("prepareSherpaOnnx") {
    group = "asr"
    description = "Download and unpack the sherpa-onnx Android AAR and iOS xcframework"
    val outDir = thirdParty.dir("sherpa-onnx").asFile
    val required = listOf(
        File(outDir, "sherpa-onnx-$sherpaVersion.aar"),
        File(outDir, "SherpaOnnxC.xcframework/ios-arm64/SherpaOnnxC.framework/Headers/sherpa-onnx/c-api/c-api.h"),
        File(outDir, "SherpaOnnxC.xcframework/ios-arm64_x86_64-simulator/SherpaOnnxC.framework/Headers/sherpa-onnx/c-api/c-api.h"),
    )
    outputs.upToDateWhen { required.all { it.isFile && it.length() > 0L } }
    doLast {
        outDir.mkdirs()
        val dl = downloads.asFile.also { it.mkdirs() }
        val aar = required[0]
        if (!aar.isFile) {
            val src = File(dl, aar.name)
            fetch("https://github.com/k2-fsa/sherpa-onnx/releases/download/v$sherpaVersion/${aar.name}", src)
            src.copyTo(aar, overwrite = true)
        }
        if (!required[1].isFile) {
            val zip = File(dl, "SherpaOnnxC.xcframework.zip")
            fetch("https://github.com/k2-fsa/sherpa-onnx/releases/download/xcframework/sherpa-onnx-v$sherpaVersion-ios-shared-onnxruntime-static.xcframework.zip", zip)
            runTool("tar", "-xf", zip.absolutePath, "-C", outDir.absolutePath, dir = outDir)
        }
        if (required.any { !it.isFile || it.length() == 0L }) throw GradleException("sherpa-onnx artifacts incomplete under ${outDir.path}")
    }
}

tasks.register("prepareModel") {
    group = "asr"
    description = "Download the streaming zh/ja model and stage encoder/decoder/joiner/tokens into models/asr"
    val outDir = modelsDir.asFile
    val required = listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt").map { File(outDir, it) }
    outputs.upToDateWhen { required.all { it.isFile && it.length() > 0L } }
    doLast {
        outDir.mkdirs()
        val dl = downloads.asFile.also { it.mkdirs() }
        val archive = File(dl, "$modelArchive.tar.bz2")
        fetch("https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/$modelArchive.tar.bz2", archive)
        val extractDir = thirdParty.dir("model-extract").asFile
        val marker = File(extractDir, ".extracted")
        if (!marker.isFile) {
            extractDir.mkdirs()
            runTool("tar", "-xf", archive.absolutePath, "-C", extractDir.absolutePath, dir = extractDir)
            marker.writeText(modelArchive)
        }
        val files = extractDir.walkTopDown().filter { it.isFile }.toList()
        val tokens = files.filter { it.name == "tokens.txt" }.sortedBy { it.path }.firstOrNull()
            ?: throw GradleException("tokens.txt not found in $modelArchive")
        fun pick(prefix: String): File {
            val inDir = files.filter { it.parentFile == tokens.parentFile && it.name.startsWith(prefix) && it.name.endsWith(".onnx") }
            val candidates = inDir.ifEmpty { files.filter { it.name.startsWith(prefix) && it.name.endsWith(".onnx") } }
            val int8 = candidates.filter { it.name.contains("int8") }
            return (int8.ifEmpty { candidates }).sortedBy { it.path }.lastOrNull()
                ?: throw GradleException("$prefix*.onnx not found in $modelArchive")
        }
        val picks = mapOf(
            "encoder.onnx" to pick("encoder"),
            "decoder.onnx" to pick("decoder"),
            "joiner.onnx" to pick("joiner"),
            "tokens.txt" to tokens,
        )
        picks.forEach { (name, src) -> if (src != File(outDir, name)) src.copyTo(File(outDir, name), overwrite = true) }
        val wav = files.filter { it.extension.equals("wav", ignoreCase = true) }.sortedBy { it.path }.firstOrNull()
        if (wav != null && wav != File(outDir, "test.wav")) wav.copyTo(File(outDir, "test.wav"), overwrite = true)
        File(outDir, "SOURCE.txt").writeText(buildString {
            appendLine("url=https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/$modelArchive.tar.bz2")
            picks.forEach { (name, src) -> appendLine("$name=${src.name} (${src.length()} bytes)") }
            if (wav != null) appendLine("test.wav=${wav.name}")
        })
        if (required.any { !it.isFile || it.length() == 0L }) throw GradleException("model files incomplete under ${outDir.path}")
    }
}