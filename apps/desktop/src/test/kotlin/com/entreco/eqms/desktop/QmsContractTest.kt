package com.entreco.eqms.desktop

import com.entreco.eqms.feature.document.DocumentPageSetup
import com.entreco.eqms.feature.document.StyleRequest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Drives the real native `qms` (built by Gradle's buildQms) through the desktop adapters. */
class QmsContractTest {
    // Not exported to the whole test task: the opt-in latency benchmarks key off EQMS_QMS_PATH.
    private val executable = (System.getenv("EQMS_QMS_PATH")?.takeIf(String::isNotBlank)
        ?: Path.of("..", "..", "target", "release", if (System.getProperty("os.name").startsWith("Windows")) "qms.exe" else "qms")
            .toAbsolutePath().normalize().toString()).also {
        check(Files.isExecutable(Path.of(it))) { "qms executable missing at $it: run cargo build --release -p eqms-cli." }
    }

    private fun project(): String {
        val dir = Files.createTempDirectory("eqms-contract")
        val init = WorkspaceCli(executable).execute(WorkspaceOperation.Create, dir)
        assertTrue(init is WorkspaceCommandResult.Success, "$init")
        for ((key, value) in listOf("user.name" to "Contract Test", "user.email" to "contract@example.invalid")) {
            assertEquals(0, executeProcess("git", listOf("-C", dir.toString(), "config", key, value)).exitCode)
        }
        return dir.toString()
    }

    @Test
    fun installedQmsSatisfiesTheCompatibilityProbe() {
        assertNull(QmsCompatibility.outdatedMessage(executable) { executeProcess(executable, it) })
    }

    @Test
    fun createRenderBufferRenderSavedAndTemplatePreviewWorkAgainstTheRealCli() = runBlocking {
        val project = project()
        val documents = DesktopDocumentCapabilities(executable)
        val created = documents.createDocument(project, "Contract", "# Heading\n\nBody\n", DocumentPageSetup()).getOrThrow()

        val buffer = documents.renderBuffer(project, "Contract", "# Heading\n", StyleRequest()).getOrThrow()
        assertNotNull(buffer.style)

        val saved = documents.renderSaved(project, created, StyleRequest(saved = created)).getOrThrow()
        assertNotNull(saved.style)

        val template = documents.listTemplates(project).getOrThrow().first()
        val previewed = documents.renderSaved(project, created, StyleRequest(saved = created, chosen = template)).getOrThrow()
        assertNotNull(previewed.style)

        val updated = documents.saveDocument(project, created.id, created.revision, "Contract", "# Heading\n\nMore\n", DocumentPageSetup()).getOrThrow()
        assertEquals(created.id, updated.id)
    }
}

internal val compatibleQmsVersion: String =
    """{"schema_version":2,"status":"ok","command":"version","timestamp_unix_ms":1,"findings":[],"references":[],"data":{"version":"0.1.0","capabilities":[${QmsCompatibility.required.joinToString(",") { "\"$it\"" }}]},"error":null}"""
