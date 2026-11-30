package com.entreco.eqms.desktop

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.*
import kotlinx.serialization.json.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import com.entreco.eqms.feature.document.DocumentPageSetup
import com.entreco.eqms.feature.document.DocumentStatus
import com.entreco.eqms.feature.document.PageOrientation
import com.entreco.eqms.feature.document.PageSize

class DesktopDocumentCapabilitiesTest {
    private val id = "DOC-${"0".repeat(32)}"
    private val revision = "a".repeat(40)
    private val document = """{"id":"$id","title":"Policy","body":"# Policy\n","status":"Draft","revision":"$revision","content_hash":"sha256:${"b".repeat(64)}","event_hash":"${"c".repeat(64)}","configured_author":"Test <test@example.invalid>","local_timestamp":"1.000000000","page":{"size":"A4","orientation":"portrait","margin_top_mm":25.4,"margin_right_mm":25.4,"margin_bottom_mm":25.4,"margin_left_mm":25.4,"header":"{title}","footer":"Page {page} of {total}"}}"""
    private fun response(command: String, data: String) =
        """{"schema_version":2,"status":"ok","command":"document.$command","timestamp_unix_ms":1792600000000,"findings":[],"references":[],"data":$data,"error":null}"""

    @Test
    fun createAndSaveSendBodyOnStdinAndArgumentsWithoutShell() = runBlocking {
        val calls = mutableListOf<Pair<List<String>, String?>>()
        val capabilities = DesktopDocumentCapabilities("test-qms", DocumentExecutor { executable, args, input ->
            assertEquals("test-qms", executable)
            calls += args to input
            ProcessResult(0, response(args[1], document))
        })
        val draft = capabilities.createDocument("project with spaces", "Policy", "# Policy\n").getOrThrow()
        assertEquals(id, draft.id)
        assertEquals(
            listOf("document", "create", "--json", "project with spaces", "--title", "Policy") to "# Policy\n",
            calls.first(),
        )
        capabilities.saveDocument("project with spaces", id, revision, "Policy", "# Policy\n").getOrThrow()
        assertEquals(listOf(id, "--title", "Policy", "--expected", revision), calls.last().first.takeLast(5))
    }

    @Test
    fun pageMetadataIsDecodedAndSentAsExplicitOptionsOnlyWhenSupplied() = runBlocking {
        val calls = mutableListOf<List<String>>()
        val capabilities = DesktopDocumentCapabilities("test-qms", DocumentExecutor { _, args, _ ->
            calls += args
            ProcessResult(0, response(args[1], document))
        })
        val draft = capabilities.createDocument("p", "Policy", "").getOrThrow()
        assertEquals(DocumentPageSetup(), draft.page)
        assertFalse(calls.last().contains("--page-size"))
        val page = DocumentPageSetup(
            size = PageSize.Letter, orientation = PageOrientation.Landscape, marginTopMm = 10.0,
            headerTemplate = "", footerTemplate = "-{page}-",
        )
        capabilities.saveDocument("p", id, revision, "Policy", "", page).getOrThrow()
        val args = calls.last()
        assertEquals("Letter", args[args.indexOf("--page-size") + 1])
        assertEquals("landscape", args[args.indexOf("--orientation") + 1])
        assertEquals("10.0", args[args.indexOf("--margin-top") + 1])
        assertEquals("", args[args.indexOf("--header") + 1])
        assertEquals("-{page}-", args[args.indexOf("--footer") + 1])
    }

    @Test
    fun missingOrInvalidPageMetadataIsRejected() = runBlocking {
        for (broken in listOf(document.replace("\"size\":\"A4\"", "\"size\":\"A5\""), document.replace("\"page\":{", "\"x\":{"))) {
            val capabilities = DesktopDocumentCapabilities("qms", DocumentExecutor { _, args, _ ->
                ProcessResult(0, response(args[1], broken))
            })
            assertTrue(capabilities.createDocument("p", "Policy", "").isFailure)
        }
    }

    @Test
    fun listHistoryAndDiffDecodeExpectedShapes() = runBlocking {
        val capabilities = DesktopDocumentCapabilities("qms", DocumentExecutor { _, args, _ ->
            ProcessResult(0, response(args[1], if (args[1] == "diff") "\"-old\\n+new\\n\"" else "[$document]"))
        })
        assertEquals(1, capabilities.listDocuments("project").getOrThrow().size)
        assertEquals(revision, capabilities.documentHistory("project", id).getOrThrow().single().revision)
        assertEquals("-old\n+new\n", capabilities.documentDiff("project", id, revision, revision).getOrThrow())
    }

    @Test
    fun historySnapshotUsesOneRequestAndRejectsInconsistentRevisionAndLifecycleData() = runBlocking {
        val reviewedRevision = "d".repeat(40)
        val reviewedDocument = document
            .replace("\"revision\":\"$revision\"", "\"revision\":\"$reviewedRevision\"")
            .replace("\"event_hash\":\"${"c".repeat(64)}\"", "\"event_hash\":\"${"d".repeat(64)}\"")
            .replace("\"status\":\"Draft\"", "\"status\":\"In Review\"")
        val event = """{"revision":"$reviewedRevision","event_hash":"${"d".repeat(64)}","content_hash":"sha256:${"b".repeat(64)}","from_status":"Draft","to_status":"In Review","local_timestamp":"2"}"""
        val valid = """{"revisions":[$reviewedDocument,$document],"lifecycle_events":[$event]}"""
        val calls = mutableListOf<List<String>>()
        val capabilities = DesktopDocumentCapabilities("qms", DocumentExecutor { _, args, _ ->
            calls += args
            ProcessResult(0, response("history-snapshot", valid))
        })
        val snapshot = capabilities.documentHistorySnapshot("project", id).getOrThrow()
        assertEquals(1, calls.size)
        assertEquals(listOf("document", "history-snapshot", "--json", "project", id), calls.single())
        assertEquals(listOf(reviewedRevision, revision), snapshot.revisions.map { it.revision })
        assertEquals(reviewedRevision, snapshot.lifecycleEvents.single().revision)

        val inconsistent = listOf(
            """{"revisions":[$reviewedDocument,$document],"lifecycle_events":[]}""",
            """{"revisions":[$reviewedDocument,$document],"lifecycle_events":[$event,$event]}""",
            valid.replace(event, event.replace(reviewedRevision, "e".repeat(40))),
            valid.replace(
                event,
                event.replace(
                    "\"content_hash\":\"sha256:${"b".repeat(64)}\"",
                    "\"content_hash\":\"sha256:${"e".repeat(64)}\"",
                ),
            ),
            """{"revisions":[],"lifecycle_events":[]}""",
        )
        inconsistent.forEach { data ->
            val malformed = DesktopDocumentCapabilities("qms", DocumentExecutor { _, _, _ ->
                ProcessResult(0, response("history-snapshot", data))
            })
            assertTrue(malformed.documentHistorySnapshot("project", id).isFailure, data)
        }
    }

    @Test
    fun malformedProtocolAndWrongDocumentCannotLookSuccessful() = runBlocking {
        val invalid = listOf(
            "not JSON",
            response("save", document).replace("\"schema_version\":2", "\"schema_version\":\"2\""),
            response("create", document),
            response("save", document.replace("\"Draft\"", "\"Approved\"")),
            response("save", document.replace(id, "DOC-${"1".repeat(32)}")),
            response("save", document.replace("\"revision\":\"$revision\"", "\"revision\":42")),
            response("save", document).replace("\"timestamp_unix_ms\":1792600000000", "\"timestamp_unix_ms\":\"bad\""),
            response("save", document).replace("\"findings\":[]", "\"findings\":{}"),
            response("save", document).replace("\"schema_version\":2", "\"schema_version\":1"),
        )
        invalid.forEach { output ->
            val capabilities = DesktopDocumentCapabilities("qms", DocumentExecutor { _, _, _ -> ProcessResult(0, output) })
            assertTrue(capabilities.saveDocument("project", id, revision, "Policy", "edits").isFailure, output)
        }
    }

    @Test
    fun usageErrorsWithoutCommandShowCliMessageButOtherMismatchesAreRejected() = runBlocking {
        fun envelope(status: String, command: String, code: String) =
            """{"schema_version":2,"status":"$status","command":$command,"timestamp_unix_ms":1792600000000,"findings":[],"references":[],"data":null,"error":{"code":"$code","message":"unexpected argument '--page-size'"}}"""
        fun save(exit: Int, output: String) = runBlocking {
            DesktopDocumentCapabilities("qms", DocumentExecutor { _, args, _ ->
                if (args == listOf("--version", "--json")) ProcessResult(0, compatibleQmsVersion) else ProcessResult(exit, output)
            }).saveDocument("project", id, revision, "Policy", "edits").exceptionOrNull()?.message
        }
        assertEquals("unexpected argument '--page-size'", save(2, envelope("error", "null", "INVALID_ARGUMENT")))
        val unexpected = "Invalid qms response: qms returned a response for an unexpected command."
        assertEquals(unexpected, save(1, envelope("error", "\"document.create\"", "OPERATION_FAILED")))
        assertEquals(unexpected, save(1, envelope("error", "null", "OPERATION_FAILED")))
        assertEquals(unexpected, save(0, envelope("error", "null", "INVALID_ARGUMENT")))
    }

    @Test
    fun usageErrorFromAnOutdatedQmsExplainsHowToRebuild() = runBlocking {
        val usage = """{"schema_version":2,"status":"error","command":null,"timestamp_unix_ms":1792600000000,"findings":[],"references":[],"data":null,"error":{"code":"INVALID_ARGUMENT","message":"unexpected argument '--style' found"}}"""
        val capabilities = DesktopDocumentCapabilities("qms", DocumentExecutor { _, args, _ ->
            if (args == listOf("--version", "--json")) ProcessResult(0, """{"schema_version":2,"status":"ok","command":"version","timestamp_unix_ms":1,"findings":[],"references":[],"data":{"version":"0.1.0"},"error":null}""")
            else ProcessResult(2, usage)
        })
        val message = capabilities.saveDocument("project", id, revision, "Policy", "edits").exceptionOrNull()?.message.orEmpty()
        assertTrue("out of date" in message && "cargo build --release -p eqms-cli" in message, message)
        assertTrue(QmsCompatibility.required.all { it in message }, message)
    }

    @Test
    fun operationalAndLaunchErrorsAreVisible() = runBlocking {
        val failed = DesktopDocumentCapabilities("qms", DocumentExecutor { _, _, _ ->
            ProcessResult(1, """{"schema_version":2,"status":"error","command":"document.create","timestamp_unix_ms":1792600000000,"findings":[],"references":[],"data":null,"error":{"code":"OPERATION_FAILED","message":"stale save"}}""")
        })
        assertEquals("stale save", failed.createDocument("project", "Policy", "").exceptionOrNull()?.message)
        val missing = DesktopDocumentCapabilities("missing", DocumentExecutor { _, _, _ -> throw IOException("not found") })
        assertEquals("not found", missing.listDocuments("project").exceptionOrNull()?.message)
    }

    @Test
    fun cancellingHistorySnapshotCancelsAndInterruptsNativeExecution() = runBlocking {
        val started = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        val capabilities = DesktopDocumentCapabilities("qms", DocumentExecutor { _, _, _ ->
            started.countDown()
            try {
                CountDownLatch(1).await()
            } catch (error: InterruptedException) {
                interrupted.countDown()
                throw error
            }
            error("Native execution should be interrupted.")
        })
        val request = async(Dispatchers.IO) { capabilities.documentHistorySnapshot("project", id) }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        request.cancelAndJoin()
        assertTrue(request.isCancelled)
        assertTrue(interrupted.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun lifecycleStatesAreStrictAndTransitionArgumentsAndContentAreValidated() = runBlocking {
        val calls = mutableListOf<List<String>>()
        var state = "Draft"
        var altered = false
        val capabilities = DesktopDocumentCapabilities("qms", DocumentExecutor { _, args, input ->
            assertNull(input)
            calls += args
            var data = document.replace("\"Draft\"", "\"$state\"")
            if (args[1] == "transition") data = data.replace(revision, "d".repeat(40))
            if (altered) data = data.replace("sha256:${"b".repeat(64)}", "sha256:${"e".repeat(64)}")
            ProcessResult(0, response(args[1], data))
        })
        val observed = capabilities.showLatestDocument("path with spaces", id).getOrThrow()
        DocumentStatus.entries.forEach { status ->
            state = status.label
            assertEquals(status, capabilities.showLatestDocument("path", id).getOrThrow().status)
        }
        state = "In Review"
        val transitioned = capabilities.transitionDocument("path with spaces", observed, DocumentStatus.InReview).getOrThrow()
        assertEquals(DocumentStatus.InReview, transitioned.status)
        assertEquals(listOf("document", "transition", "--json", "path with spaces", id, "--expected", revision, "--to", "In Review"), calls.last())
        altered = true
        assertTrue(capabilities.transitionDocument("path", observed, DocumentStatus.InReview).isFailure)
        altered = false
        state = "Unknown"
        assertTrue(capabilities.showLatestDocument("path", id).isFailure)
        state = "Approved"
        assertTrue(capabilities.transitionDocument("path", observed, DocumentStatus.InReview).isFailure)
        val validTransition = document.replace("\"Draft\"", "\"In Review\"").replace(revision, "d".repeat(40))
        for (invalid in listOf(
            validTransition.replace(id, "DOC-${"1".repeat(32)}"),
            validTransition.replace("d".repeat(40), revision),
            validTransition.replace("# Policy", "# Unexpected"),
            validTransition.replace("\"status\":\"In Review\",", ""),
        )) {
            val malformed = DesktopDocumentCapabilities("qms", DocumentExecutor { _, _, _ ->
                ProcessResult(0, response("transition", invalid))
            })
            assertTrue(malformed.transitionDocument("path", observed, DocumentStatus.InReview).isFailure, invalid)
        }
    }

    @Test
    fun lifecycleHistoryValidatesHashesStatesOrderAndDuplicateRevisions() = runBlocking {
        val event = """{"revision":"$revision","event_hash":"${"c".repeat(64)}","content_hash":"sha256:${"b".repeat(64)}","from_status":"Draft","to_status":"In Review","local_timestamp":"1"}"""
        var data = "[$event]"
        val capabilities = DesktopDocumentCapabilities("qms", DocumentExecutor { _, args, _ ->
            ProcessResult(0, response(args[1], data))
        })
        assertEquals(DocumentStatus.InReview, capabilities.documentLifecycleHistory("project", id).getOrThrow().single().to)
        for (invalid in listOf("[$event,$event]", "[$event]".replace("In Review", "Unknown"), "[$event]".replace("\"Draft\"", "\"Effective\""), "[$event]".replace(revision, "invalid"), "{}")) {
            data = invalid
            assertTrue(capabilities.documentLifecycleHistory("project", id).isFailure, invalid)
        }
        data = "[]"
        assertTrue(capabilities.documentLifecycleHistory("project", id).getOrThrow().isEmpty())
    }

    @Test
    fun listTemplatesUsesTheTemplateGroupAndIsDecodedStrictly() = runBlocking {
        val calls = mutableListOf<List<String>>()
        var data = """[{"id":"formal-sop","version":2,"name":"Formal SOP","document_type":"SOP","source":"project","sections":3,"content_hash":"sha256:${"a".repeat(64)}"}]"""
        val capabilities = DesktopDocumentCapabilities("qms", DocumentExecutor { _, args, _ ->
            calls += args
            ProcessResult(0, """{"schema_version":2,"status":"ok","command":"template.list","timestamp_unix_ms":1,"findings":[],"references":[],"data":$data,"error":null}""")
        })
        val templates = capabilities.listTemplates("proj").getOrThrow()
        assertEquals(listOf("template", "list", "--json", "proj"), calls.single())
        assertEquals("Formal SOP", templates.single().name)
        assertEquals(2, templates.single().version)
        data = """[{"id":"x","version":0,"name":"X","document_type":"D","source":"project"}]"""
        assertTrue(capabilities.listTemplates("proj").isFailure)
    }

    @Test
    fun styledBufferRenderSendsProjectPinAndChosenTemplate() = runBlocking {
        val calls = mutableListOf<Pair<List<String>, String?>>()
        val capabilities = DesktopDocumentCapabilities("qms", DocumentExecutor { _, args, input ->
            calls += args to input
            ProcessResult(1, """{"schema_version":2,"status":"error","command":"document.render-buffer","timestamp_unix_ms":1,"findings":[],"references":[],"data":null,"error":{"code":"x","message":"stop","details":null}}""")
        })
        val saved = com.entreco.eqms.feature.document.DocumentSnapshot(
            id, "T", "", revision, "sha256:${"b".repeat(64)}", "e", "a", "t", DocumentStatus.Draft,
            template = com.entreco.eqms.feature.document.TemplatePin("formal-sop", 1, "sha256:${"d".repeat(64)}"))
        capabilities.renderBuffer("proj", "T", "body", com.entreco.eqms.feature.document.StyleRequest(saved, null))
        val pinned = Json.parseToJsonElement(calls.last().second!!).jsonObject
        assertEquals(listOf("document", "render-buffer", "--json", "--project", "proj"), calls.last().first)
        assertEquals("formal-sop", pinned.getValue("template").jsonObject.getValue("id").jsonPrimitive.content)
        assertNotNull(pinned.getValue("template").jsonObject["hash"])
        capabilities.renderBuffer("proj", "T", "body", com.entreco.eqms.feature.document.StyleRequest(saved,
            com.entreco.eqms.feature.document.TemplateSummary("other", 3, "Other", "SOP", "project")))
        val chosen = Json.parseToJsonElement(calls.last().second!!).jsonObject.getValue("template").jsonObject
        assertEquals("other", chosen.getValue("id").jsonPrimitive.content)
        assertNull(chosen["hash"])
    }
}
