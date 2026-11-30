package com.entreco.eqms.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.window.application
import com.entreco.eqms.feature.scaffold.ProjectScreen
import com.entreco.eqms.feature.scaffold.DesktopChrome
import com.entreco.eqms.feature.ui.LocalDialogWindows
import java.io.IOException
import java.nio.file.Path
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

internal enum class WorkspaceOperation(val command: String, val label: String) {
    Create("init", "Create project"),
    Open("verify", "Open project"),
}

internal sealed interface WorkspaceCommandResult {
    data class Success(val path: String) : WorkspaceCommandResult
    data class Failure(val message: String) : WorkspaceCommandResult
}

internal data class ProcessResult(val exitCode: Int, val output: String)

internal fun interface ProcessExecutor {
    @Throws(IOException::class, InterruptedException::class)
    fun execute(executable: String, arguments: List<String>): ProcessResult
}

internal class WorkspaceCli(
    private val executable: String = System.getenv("EQMS_QMS_PATH")?.takeIf(String::isNotBlank) ?: "qms",
    private val processExecutor: ProcessExecutor = ProcessExecutor { command, arguments ->
        executeProcess(command, arguments)
    },
) {
    fun execute(
        operation: WorkspaceOperation,
        path: Path,
        extraArguments: List<String> = emptyList(),
    ): WorkspaceCommandResult {
        val result = try {
            processExecutor.execute(
                executable,
                listOf(operation.command, "--json", path.toString()) + extraArguments,
            )
        } catch (error: IOException) {
            return WorkspaceCommandResult.Failure(
                "Could not start qms. Set EQMS_QMS_PATH to the native executable: ${error.message ?: "I/O error"}",
            )
        } catch (error: SecurityException) {
            return WorkspaceCommandResult.Failure(
                "The qms executable could not be started: ${error.message ?: "permission denied"}",
            )
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            return WorkspaceCommandResult.Failure("The qms operation was interrupted.")
        }

        val response = parseResponse(result.output)
        if (response == null) {
            return WorkspaceCommandResult.Failure("qms returned an invalid JSON response.")
        }
        if (response.qmsSchemaVersion() != 2) {
            return WorkspaceCommandResult.Failure("qms returned an unsupported JSON schema version.")
        }
        if (!response.isQmsJsonV2Envelope()) {
            return WorkspaceCommandResult.Failure("qms returned an invalid JSON response.")
        }
        if (response.stringValue("command") != operation.command && !response.isCliUsageError(result.exitCode)) {
            return WorkspaceCommandResult.Failure("qms returned a response for an unexpected command.")
        }
        if (result.exitCode != 0) {
            if (response.stringValue("status") != "error") {
                return WorkspaceCommandResult.Failure(
                    "qms ${operation.command} failed with exit code ${result.exitCode}.",
                )
            }
            if (response.isCliUsageError(result.exitCode)) {
                QmsCompatibility.outdatedMessage(executable) { processExecutor.execute(executable, it) }
                    ?.let { return WorkspaceCommandResult.Failure(it) }
            }
            return WorkspaceCommandResult.Failure(
                response.errorMessage()
                    ?: "qms ${operation.command} failed with exit code ${result.exitCode}.",
            )
        }
        if (response.stringValue("status") != "ok") {
            return WorkspaceCommandResult.Failure("qms returned an unsuccessful response.")
        }
        val projectPath = (response["data"] as? JsonObject)?.stringValue("path")
            ?: return WorkspaceCommandResult.Failure("qms returned a response without a project path.")
        if (projectPath.isBlank()) {
            return WorkspaceCommandResult.Failure("qms returned an empty project path.")
        }
        return WorkspaceCommandResult.Success(projectPath)
    }

    /** Runs `qms project branding show` and returns its validated `data` object. */
    fun brandingData(path: Path): Result<JsonObject> =
        brandingCommand("show", listOf("--json", path.toString()))

    /** Runs `qms project branding set`, which journals the change; returns the recorded branding. */
    fun brandingSet(path: Path, arguments: List<String>): Result<JsonObject> =
        brandingCommand("set", listOf("--json") + arguments + path.toString())

    /** Runs the workspace-free `qms project branding preview`; nothing is written. */
    fun brandingPreview(arguments: List<String>): Result<JsonObject> =
        brandingCommand("preview", listOf("--json") + arguments)

    private fun brandingCommand(operation: String, arguments: List<String>): Result<JsonObject> {
        val result = try {
            processExecutor.execute(executable, listOf("project", "branding", operation) + arguments)
        } catch (error: IOException) {
            return Result.failure(IOException("Could not start qms: ${error.message ?: "I/O error"}"))
        } catch (error: SecurityException) {
            return Result.failure(IOException("The qms executable could not be started."))
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            return Result.failure(IOException("The qms operation was interrupted."))
        }
        val response = parseResponse(result.output)
        if (response == null || !response.isQmsJsonV2Envelope()) {
            return Result.failure(IOException("qms returned an invalid JSON response."))
        }
        if (result.exitCode != 0 || response.stringValue("status") != "ok") {
            return Result.failure(IOException(response.errorMessage() ?: "qms project branding $operation failed."))
        }
        if (response.stringValue("command") != "project.branding.$operation") {
            return Result.failure(IOException("qms returned a response for an unexpected command."))
        }
        val data = response["data"] as? JsonObject
            ?: return Result.failure(IOException("qms returned a response without branding data."))
        return Result.success(data)
    }
}

private fun parseResponse(output: String): JsonObject? =
    try {
        Json.parseToJsonElement(output.trim()).jsonObject
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalStateException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

internal fun executeProcess(
    executable: String,
    arguments: List<String>,
    input: String? = null,
    environment: Map<String, String> = emptyMap(),
): ProcessResult {
    val builder = ProcessBuilder(listOf(executable) + arguments).redirectErrorStream(true)
    builder.environment().putAll(environment)
    val process = builder.start()
    val writeError = java.util.concurrent.atomic.AtomicReference<IOException?>()
    val readError = java.util.concurrent.atomic.AtomicReference<IOException?>()
    val output = java.util.concurrent.atomic.AtomicReference("")
    val reader = Thread({
        try {
            output.set(process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        } catch (error: IOException) {
            readError.set(error)
        }
    }, "qms-stdout-${process.pid()}").apply { isDaemon = true; start() }
    val writer = Thread({
        try {
            process.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(input ?: "") }
        } catch (error: IOException) {
            writeError.set(error)
        }
    }, "qms-stdin-${process.pid()}").apply { isDaemon = true; start() }
    try {
        val exit = process.waitFor()
        reader.join()
        writer.join()
        readError.get()?.let { throw it }
        // A rejected command can exit before consuming stdin; preserve its diagnostic response.
        if (exit == 0) writeError.get()?.let { throw it }
        return ProcessResult(exit, output.get())
    } finally {
        if (process.isAlive) process.destroyForcibly()
        var interrupted = Thread.interrupted()
        fun finish(action: () -> Unit) {
            while (true) {
                try { action(); return } catch (_: InterruptedException) { interrupted = true }
            }
        }
        finish { process.waitFor() }
        listOf(process.outputStream, process.inputStream, process.errorStream).forEach {
            try { it.close() } catch (_: IOException) { /* Preserve the operation's result or original exception. */ }
        }
        finish { reader.join() }
        finish { writer.join() }
        if (interrupted) Thread.currentThread().interrupt()
    }
}

fun main() {
    System.setProperty("apple.awt.application.name", "DutchDoxx")
    System.setProperty("apple.laf.useScreenMenuBar", "true")
    val preferences = DesktopPreferences()
    val version = desktopVersion()
    val updates = DesktopUpdates(version)
    val chrome = DesktopChrome(
        version, preferences.readDark(), preferences::saveDark, updates::check, updates::open,
        aboutLogo = { DesktopLogo() },
        initialProject = preferences.readProject(),
        initialRecents = preferences.readRecents(),
        saveProjects = preferences::saveProjects,
    )
    launchDesktop(chrome)
}

private fun launchDesktop(chrome: DesktopChrome) = application {
    val capabilities = remember { DesktopProjectCapabilities() }
    val documents = remember { DesktopDocumentCapabilities() }
    var closeRequested by remember { mutableStateOf(false) }
    val requestClose = remember { { closeRequested = true } }
    LaunchedEffect(Unit) { installTaskbarIcon() }
    DesktopWindow(
        chrome = chrome,
        onCloseRequest = requestClose,
    ) { layout ->
        DesktopMenus(chrome, requestClose)
        CompositionLocalProvider(LocalDialogWindows provides true) {
            ProjectScreen(
                capabilities, documents, closeRequested,
                onCloseHandled = { closeRequested = false },
                onCloseConfirmed = ::exitApplication,
                chrome = chrome,
                headerActionsModifier = workspaceActionsModifier(),
                layout = layout,
            )
        }
    }
}
