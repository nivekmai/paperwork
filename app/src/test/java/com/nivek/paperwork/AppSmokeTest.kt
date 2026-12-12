package com.nivek.paperwork

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import android.view.View
import android.view.ViewGroup
import android.view.MotionEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import android.os.Looper
import org.robolectric.Shadows
import androidx.lifecycle.ViewModelProvider
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import org.junit.Assert.*
import androidx.activity.compose.setContent
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], qualifiers="w411dp-h891dp-mdpi", shadows=[PreviewRendererShadow::class, PreviewPageShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppSmokeTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    @org.junit.Before fun clearSavedTextFixtures() {
        compose.runOnIdle {
            val vm=ViewModelProvider(compose.activity)[EditorModel::class.java]
            vm.savedTexts.toList().forEach(vm::deleteText)
        }
    }
    @Test fun backupMenuAndLibraryTransferKeepExistingData() {
        compose.onNodeWithText("Backup & transfer").performScrollTo().performClick()
        compose.onNodeWithText("Export signatures & text").assertIsDisplayed()
        compose.onNodeWithText("Import signatures & text").assertIsDisplayed()
        compose.onNodeWithText("Close").performScrollTo().performClick()
        val vm=compose.runOnIdle { ViewModelProvider(compose.activity)[EditorModel::class.java] }
        val backup=File(compose.activity.cacheDir,"library-transfer.json")
        compose.runOnIdle {
            vm.saveText(SavedText(label="Address",text="123 Example Street"))
            vm.saveSignature("Transfer signature",listOf(listOf(InkPoint(0f,0f),InkPoint(1f,1f))),3f)
            vm.exportLibrary(Uri.fromFile(backup))
        }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.runOnIdle {
            assertNull(vm.error)
            vm.savedTexts.toList().forEach(vm::deleteText)
            vm.signatures.toList().forEach(vm::deleteSignature)
            vm.saveText(SavedText(label="New phone",text="Keep this"))
            vm.importLibrary(Uri.fromFile(backup))
        }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.runOnIdle {
            assertNull(vm.error)
            assertEquals(setOf("Address","New phone"),vm.savedTexts.map { it.label }.toSet())
            assertEquals("Transfer signature",vm.signatures.single().name)
            vm.importLibrary(Uri.fromFile(backup))
        }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.runOnIdle {
            assertEquals(2,vm.savedTexts.size); assertEquals(1,vm.signatures.size)
            vm.signatures.toList().forEach(vm::deleteSignature)
        }
    }

    @Test @Config(qualifiers="w891dp-h411dp-land-mdpi")
    fun landscapeRespectsCameraCutoutsOnEitherSide() {
        val file=File(compose.activity.cacheDir,"cutout.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        val vm=compose.runOnIdle { ViewModelProvider(compose.activity)[EditorModel::class.java].also { it.import(Uri.fromFile(file)) } }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithContentDescription("Open page 1").performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        val initialLeft=compose.onNodeWithTag("editor-left-rail").fetchSemanticsNode().boundsInRoot.left
        val initialRight=compose.onNodeWithTag("editor-right-rail").fetchSemanticsNode().boundsInRoot.right
        fun inset(left: Int,right: Int) {
            compose.runOnIdle {
                fun host(view: View): View? {
                    if(view is androidx.compose.ui.platform.AbstractComposeView) return view
                    if(view is ViewGroup) for(i in 0 until view.childCount) host(view.getChildAt(i))?.let { return it }
                    return null
                }
                val cutout=androidx.core.view.DisplayCutoutCompat(android.graphics.Rect(left,0,right,0),
                    listOf(android.graphics.Rect(if(left>0) 0 else 891-right,100,if(left>0) left else 891,200)))
                val insets=androidx.core.view.WindowInsetsCompat.Builder()
                    .setDisplayCutout(cutout)
                    .setInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout(),androidx.core.graphics.Insets.of(left,0,right,0)).build()
                androidx.core.view.ViewCompat.dispatchApplyWindowInsets(host(compose.activity.window.decorView)!!,insets)
            }
        }
        inset(40,0)
        assertEquals(initialLeft+40,compose.onNodeWithTag("editor-left-rail").fetchSemanticsNode().boundsInRoot.left,.1f)
        assertTrue(compose.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot.left>=40f)
        inset(0,48)
        assertEquals(initialLeft,compose.onNodeWithTag("editor-left-rail").fetchSemanticsNode().boundsInRoot.left,.1f)
        assertEquals(initialRight-48,compose.onNodeWithTag("editor-right-rail").fetchSemanticsNode().boundsInRoot.right,.1f)
        assertTrue(compose.onNodeWithContentDescription("Export").fetchSemanticsNode().boundsInRoot.right<=initialRight-48)
    }

    @Test @Config(qualifiers="w640dp-h360dp-land-mdpi")
    fun compactLandscapeControlsRemainReachable() = landscapeEditorKeepsPageTallAndSideControlsUsable()

    @Test @Config(qualifiers="w891dp-h411dp-land-mdpi")
    fun landscapeEditorKeepsPageTallAndSideControlsUsable() {
        val file=File(compose.activity.cacheDir,"landscape.pdf")
        PDDocument().use { doc -> repeat(2) { doc.addPage(PDPage()) }; doc.save(file) }
        val vm=compose.runOnIdle { ViewModelProvider(compose.activity)[EditorModel::class.java].also { it.import(Uri.fromFile(file)) } }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithContentDescription("Open page 1").performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        val page=compose.onNodeWithTag("editor-page").fetchSemanticsNode().boundsInRoot
        val left=compose.onNodeWithTag("editor-left-rail").fetchSemanticsNode().boundsInRoot
        val right=compose.onNodeWithTag("editor-right-rail").fetchSemanticsNode().boundsInRoot
        assertTrue("Page should retain landscape height: $page",page.height>=280f)
        assertTrue(left.right<=page.left && page.right<=right.left)
        compose.onNodeWithText("Shape").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Square").performClick()
        val original=vm.draft!!.marks.single()
        compose.runOnIdle {
            val root=compose.activity.window.decorView
            val bitmap=android.graphics.Bitmap.createBitmap(root.width,root.height,android.graphics.Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bitmap))
            val output=File("build/test-artifacts/landscape-${root.width}.png"); output.parentFile?.mkdirs()
            output.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
            bitmap.recycle()
        }
        compose.onNodeWithContentDescription("Nudge right").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(vm.draft!!.marks.single().x>original.x) }
        compose.onNodeWithContentDescription("Edit style").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Style preview").assertIsDisplayed()
        compose.onNodeWithText("Apply").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Quick color").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Quick picker tray").assertIsDisplayed()
        compose.onNodeWithContentDescription("Quick #2454B5",ignoreCase=true).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(0xff2454b5.toInt(),vm.draft!!.marks.single().color) }
        compose.onNodeWithContentDescription("Next page").performScrollTo().performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithText("Page 2 / 2").assertIsDisplayed()
        compose.onNodeWithContentDescription("All pages").performClick()
        compose.onNodeWithTag("document-pages").assertIsDisplayed()
    }

    @Test fun scrollingListRendersNewPdfDetailBeyondTheOldZoomLimit() {
        val file=File(compose.activity.cacheDir,"deep-zoom.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        val vm=compose.runOnIdle { ViewModelProvider(compose.activity)[EditorModel::class.java].also { it.import(Uri.fromFile(file)) } }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        PreviewPageShadow.lastTransform=null
        val viewport=compose.onNodeWithTag("document-zoom")
        repeat(16) { val action=viewport.fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label=="Zoom in" }; compose.runOnIdle { action.action() } }
        assertEquals("Zoom: 3200%",viewport.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        compose.waitUntil(20_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            val matrix=PreviewPageShadow.lastTransform
            val values=FloatArray(9)
            matrix?.getValues(values)
            values[0]>10f
        }
        compose.runOnIdle { assertFalse(vm.pageFocused) }
    }

    @Test fun imageExportOptionsShowPixelSizeAndPreservePageOrder() {
        var chosen: List<Int>?=null
        var chosenDpi=0
        compose.activity.setContent { PaperworkTheme {
            ExportOptions(Draft("images","Plan",3),{}, {_,_->},onImages={pages,dpi,share -> assertFalse(share); chosen=pages; chosenDpi=dpi },
                pageSizes=List(3) { PageSize(2592f,1728f) })
        } }
        compose.onNodeWithText("PNG images").performScrollTo().performClick()
        compose.onNodeWithText("10800 × 7200 pixels").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("600 DPI").performScrollTo().performClick()
        compose.onNodeWithText("21600 × 14400 pixels").performScrollTo().assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performScrollTo().performTextReplacement("3,1")
        compose.onNodeWithText("Save images").performScrollTo().performClick()
        assertEquals(listOf(2,0),chosen); assertEquals(600,chosenDpi)
    }

    @Test fun scrollingListPinchesWithoutOpeningAPageAndRemembersZoom() {
        val file=File(compose.activity.cacheDir,"pinch-pages.pdf")
        PDDocument().use { doc -> repeat(4) { doc.addPage(PDPage()) }; doc.save(file) }
        val vm=compose.runOnIdle { ViewModelProvider(compose.activity)[EditorModel::class.java].also { it.import(Uri.fromFile(file)) } }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        val viewport=compose.onNodeWithTag("document-zoom")
        viewport.performTouchInput {
            down(0,Offset(center.x-40f,center.y)); down(1,Offset(center.x+40f,center.y))
            updatePointerTo(0,Offset(center.x-80f,center.y)); updatePointerTo(1,Offset(center.x+80f,center.y)); move()
            up(1); moveTo(0,Offset(center.x-75f,center.y+4f)); up(0)
        }
        compose.runOnIdle { assertFalse(vm.pageFocused) }
        assertEquals("Zoom: 200%",viewport.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        val pageBefore=compose.onNodeWithContentDescription("Open page 1").getUnclippedBoundsInRoot()
        viewport.performTouchInput { swipe(start=Offset(center.x,center.y),end=Offset(center.x+70f,center.y),durationMillis=300) }
        val pageAfter=compose.onNodeWithContentDescription("Open page 1").getUnclippedBoundsInRoot()
        assertTrue(pageAfter.left>pageBefore.left)
        viewport.performTouchInput { swipe(start=Offset(center.x,center.y),end=Offset(center.x,center.y-80f),durationMillis=300) }
        assertTrue(compose.onNodeWithContentDescription("Open page 1").getUnclippedBoundsInRoot().top<pageAfter.top)
        compose.onNodeWithContentDescription("Open page 1").performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        assertTrue(vm.pageFocused)
        compose.onNodeWithContentDescription("All pages").performClick()
        assertEquals("Zoom: 200%",viewport.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        compose.activityRule.scenario.recreate()
        assertEquals("Zoom: 200%",viewport.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        compose.onNodeWithTag("document-pages").performScrollToIndex(3)
        compose.onNodeWithTag("document-pages").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f,10000f) }
        val last=compose.onNodeWithContentDescription("Open page 4").fetchSemanticsNode()
        val coordinates=last.layoutInfo.coordinates
        val bottom=coordinates.localToRoot(Offset(0f,coordinates.size.height.toFloat())).y
        val bounds=viewport.fetchSemanticsNode().boundsInRoot
        assertTrue("Last page bottom $bottom; viewport $bounds",bottom<=bounds.bottom && bottom>(bounds.top+bounds.bottom)/2)
        compose.runOnIdle { assertFalse(vm.pageFocused) }
    }

    @Test fun scrollablePagesOpenFocusedEditingAndReturnToTheSamePlace() {
        val file=File(compose.activity.cacheDir,"scrollable.pdf")
        PDDocument().use { doc -> repeat(6) { doc.addPage(PDPage()) }; doc.save(file) }
        val vm=compose.runOnIdle { ViewModelProvider(compose.activity)[EditorModel::class.java].also { it.import(Uri.fromFile(file)) } }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        val documentId=vm.draft!!.id
        assertFalse(vm.pageFocused)
        compose.onNodeWithTag("document-pages").assertIsDisplayed().performScrollToIndex(3)
        val position=compose.onNodeWithContentDescription("Open page 4").fetchSemanticsNode().boundsInRoot.top
        compose.onNodeWithContentDescription("Open page 4").performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        assertTrue(vm.pageFocused); assertEquals(3,vm.page)
        compose.onNodeWithText("Page 4 / 6").assertIsDisplayed()
        compose.onNodeWithText("Shape").performClick()
        compose.onNodeWithContentDescription("Square").performClick()
        assertEquals(3,vm.draft!!.marks.single().page)
        compose.onNodeWithContentDescription("All pages").performClick()
        assertFalse(vm.pageFocused)
        assertEquals(position,compose.onNodeWithContentDescription("Open page 4").fetchSemanticsNode().boundsInRoot.top,.1f)
        compose.activityRule.scenario.recreate()
        compose.onNodeWithContentDescription("Open page 4").assertIsDisplayed().performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithContentDescription("Undo").performClick()
        assertTrue(vm.draft!!.marks.isEmpty())
        compose.onNodeWithContentDescription("Redo").performClick()
        compose.onNodeWithContentDescription("Next page").performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithText("Page 5 / 6").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Open page 5").assertIsDisplayed()
        compose.onNodeWithContentDescription("Export").performClick()
        compose.onNodeWithText("Export PDF").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("document-pages").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Your drafts").assertIsDisplayed()
        assertEquals(3,vm.files.drafts().single { it.id==documentId }.marks.single().page)
    }

    @Test fun savedTextCanBeCreatedEditedAndDeletedFromHome() {
        compose.onNodeWithText("Manage saved text (0)").performScrollTo().performClick()
        compose.onNodeWithText("Add saved text").performClick()
        compose.onNodeWithText("Save text").assertIsNotEnabled()
        compose.onNode(hasSetTextAction() and hasText("Label")).performTextInput("Address")
        compose.onNode(hasSetTextAction() and hasText("Text to insert")).performTextInput("123 Example Street\nExample City")
        compose.activityRule.scenario.recreate()
        compose.onNode(hasSetTextAction() and hasText("Text to insert")).assertIsDisplayed()
        compose.onNodeWithText("Save text").performClick()
        compose.onNodeWithText("123 Example Street\nExample City").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit saved text: Address").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Text to insert")).performTextReplacement("456 Other Street\nUnit 2")
        compose.onNodeWithText("Save text").performClick()
        compose.runOnIdle { assertEquals("456 Other Street\nUnit 2",ViewModelProvider(compose.activity)[EditorModel::class.java].files.savedTexts().single().text) }
        compose.onNodeWithContentDescription("Delete saved text: Address").performScrollTo().performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Manage saved text (0)").assertIsDisplayed()
    }

    @Test fun textPresetsInsertAtViewportCenterAndRemainIndependent() {
        val file=File(compose.activity.cacheDir,"text-presets.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        lateinit var vm: EditorModel
        compose.runOnUiThread {
            vm=ViewModelProvider(compose.activity)[EditorModel::class.java]
            vm.saveText(SavedText(label="Address",text="Jordan Example\n123 Example Street\nUnit 2\nExample City\n12345"))
            vm.saveSignature("Jordan Example",listOf(listOf(InkPoint(0f,0f),InkPoint(1f,1f))),3f)
            vm.import(Uri.fromFile(file))
        }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithContentDescription("Open page 1").performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithContentDescription("Export").assertIsDisplayed()
        compose.runOnIdle { pageEditor().canvas.restoreViewport(PageViewport(3f,360f,480f)) }
        val before=compose.runOnIdle { pageEditor().canvas.viewport()!! }
        val scale=compose.runOnIdle { pageEditor().canvas.pageScale() }
        compose.onNodeWithText("Text").performClick()
        compose.onNodeWithText("Address").performScrollTo().performClick()
        val placed=vm.draft!!.marks.single()
        assertEquals("Jordan Example\n123 Example Street\nUnit 2\nExample City\n12345",placed.text)
        assertTrue(placed.height>=MarkPainter.textLayout(placed).height)
        assertEquals(before.centerX,placed.x+placed.width/2,.01f)
        assertEquals(before.centerY,placed.y+placed.height/2,.01f)
        compose.runOnIdle { assertNull(pageEditor().activeInput); assertEquals(scale,pageEditor().canvas.pageScale(),.001f) }
        compose.onNodeWithContentDescription("Undo").performClick()
        assertTrue(vm.draft!!.marks.isEmpty())
        compose.onNodeWithContentDescription("Redo").performClick()
        compose.onNodeWithText("Text").performClick()
        compose.onNodeWithText(currentDateText()).performClick()
        assertEquals(currentDateText(),vm.draft!!.marks.last().text)
        compose.onNodeWithText("Text").performClick()
        compose.onNodeWithText("Jordan Example").performClick()
        assertEquals("Text",vm.draft!!.marks.last().kind)
        assertEquals("Jordan Example",vm.draft!!.marks.last().text)
        compose.onNodeWithContentDescription("Save to text library").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Label")).performTextInput("Full name")
        compose.onNodeWithText("Save text").performClick()
        compose.runOnIdle {
            assertEquals("Jordan Example",vm.savedTexts.single { it.label=="Full name" }.text)
            vm.deleteText(vm.savedTexts.single { it.label=="Address" })
            vm.deleteSignature(vm.signatures.single())
            assertEquals(placed.text,vm.draft!!.marks.first().text)
            assertEquals("Jordan Example",vm.draft!!.marks.last().text)
            assertEquals(vm.draft,vm.files.drafts().single { it.id==vm.draft!!.id })
            tapText(vm.draft!!.marks.last())
            pageEditor().activeInput!!.setText("Jordan A. Example")
        }
        compose.onNodeWithContentDescription("Done editing").performClick()
        assertEquals("Jordan A. Example",vm.draft!!.marks.last().text)
        assertEquals("Jordan Example",vm.savedTexts.single().text)
    }

    @Test fun exportScreenRenders() {
        var selected: List<Int>?=null
        compose.activity.setContent { PaperworkTheme { ExportOptions(Draft("test","Test",3),{}, {pages,share -> assertFalse(share); selected=pages}) } }
        compose.onNode(hasSetTextAction()).performTextInput("3, 1")
        compose.onNodeWithText("Selected pages: 2 / 3").assertIsDisplayed()
        compose.onNodeWithText("Save PDF").performClick()
        assertEquals(listOf(2,0),selected)
        compose.onNode(hasSetTextAction()).performTextReplacement("4")
        compose.onNodeWithText("Save PDF").assertIsNotEnabled()
    }
    @Test fun opensHomeAndSignatureDrawingPad() {
        compose.onNodeWithText("Open a PDF").assertIsDisplayed()
        compose.onNodeWithText("Manage saved signatures (0)").performClick()
        compose.onNodeWithText("Draw a new signature").performClick()
        compose.onNodeWithText("Draw your signature").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Saved signatures").assertIsDisplayed()
    }
    @Test fun acceptsLandscapeDrawingThenNamesAndSavesInPortrait() {
        compose.onNodeWithText("Manage saved signatures (0)").performClick()
        compose.onNodeWithText("Draw a new signature").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Landscape initials")
        compose.onNodeWithText("Save signature").assertIsNotEnabled()
        compose.onNodeWithText("Draw in landscape").performClick()
        compose.waitForIdle()
        val shadow=Shadows.shadowOf(compose.activity)
        val request=shadow.nextStartedActivityForResult
        assertEquals(SignatureDrawingActivity::class.java.name,request.intent.component!!.className)
        val strokes=listOf(listOf(InkPoint(.1f,.2f),InkPoint(.9f,.8f)))
        val result=Signature("","",strokes,3f).json().toString()
        compose.runOnUiThread { shadow.receiveResult(request.intent,android.app.Activity.RESULT_OK,android.content.Intent().putExtra("drawing",result)) }
        compose.onNodeWithText("Redraw in landscape").performClick()
        compose.waitForIdle()
        val retry=shadow.nextStartedActivityForResult
        compose.runOnUiThread { shadow.receiveResult(retry.intent,android.app.Activity.RESULT_CANCELED,null) }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Landscape initials").assertIsDisplayed()
        compose.onNodeWithText("Save signature").performClick()
        compose.runOnIdle {
            val vm=ViewModelProvider(compose.activity)[EditorModel::class.java]
            val saved=vm.signatures.single { it.name=="Landscape initials" }
            assertEquals(strokes,saved.strokes); assertEquals(3f,saved.aspect,.001f)
            vm.deleteSignature(saved)
        }
    }
    @Test fun importsPdfAddsTextAndUndoesIt() {
        val file=File(compose.activity.cacheDir,"ui-form.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        lateinit var vm: EditorModel
        compose.runOnUiThread { vm=ViewModelProvider(compose.activity)[EditorModel::class.java]; vm.import(Uri.fromFile(file)) }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithContentDescription("Open page 1").performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        assertNull(vm.error)
        compose.onNodeWithText("Page 1 / 1").assertIsDisplayed()
        compose.onNodeWithText("Text").performClick(); compose.onNodeWithText("Blank text").performClick()
        compose.runOnIdle { pageEditor().activeInput!!.setText("Hello, Paperwork!") }
        compose.onNodeWithContentDescription("Done editing").performClick()
        assertEquals("Hello, Paperwork!",vm.draft!!.marks.single().text)
        compose.onNodeWithContentDescription("Undo").performClick()
        assertTrue(vm.draft!!.marks.isEmpty())
        compose.onNodeWithContentDescription("Redo").performClick()
        assertEquals(1,vm.draft!!.marks.size)
        // Select once, then tap again: the native input must open over the PDF.
        compose.runOnIdle { tapText(vm.draft!!.marks.single()) }
        compose.runOnIdle { assertNull(pageEditor().activeInput); tapText(vm.draft!!.marks.single()) }
        compose.runOnIdle {
            val input=pageEditor().activeInput!!
            input.setText("Updated"); input.append(" inline")
            assertEquals("Updated inline",vm.files.drafts().single { it.id==vm.draft!!.id }.marks.single().text)
        }
        compose.onNodeWithContentDescription("Done editing").performClick()
        compose.onNodeWithContentDescription("Undo").performClick()
        assertEquals("Hello, Paperwork!",vm.draft!!.marks.single().text)
        compose.onNodeWithContentDescription("Redo").performClick()
        assertEquals("Updated inline",vm.draft!!.marks.single().text)
        compose.onNodeWithContentDescription("Export").performClick()
        compose.onNodeWithText("Save PDF").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
    }
    @Test fun additionsUseZoomedViewportAndSignaturePickerPreservesIt() {
        val file=File(compose.activity.cacheDir,"viewport-form.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        lateinit var vm: EditorModel
        compose.runOnUiThread { vm=ViewModelProvider(compose.activity)[EditorModel::class.java]; vm.import(Uri.fromFile(file)) }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithContentDescription("Open page 1").performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        val view=PageViewport(3f,360f,480f)
        compose.runOnIdle { pageEditor().canvas.restoreViewport(view) }
        var insertionView=view
        var insertionScale=compose.runOnIdle { pageEditor().canvas.pageScale() }
        fun assertCentered() { compose.runOnIdle {
            val mark=vm.draft!!.marks.last()
            assertEquals(insertionView.centerX,mark.x+mark.width/2,.01f)
            assertEquals(insertionView.centerY,mark.y+mark.height/2,.01f)
            assertEquals(insertionScale,pageEditor().canvas.pageScale(),.001f)
        } }
        compose.onNodeWithText("Shape").performClick()
        compose.onNodeWithContentDescription("Circle").performClick()
        assertCentered()
        compose.runOnIdle { insertionView=pageEditor().canvas.viewport()!!; insertionScale=pageEditor().canvas.pageScale() }
        compose.onNodeWithText("Text").performClick(); compose.onNodeWithText("Blank text").performClick()
        assertCentered()
        compose.onNodeWithContentDescription("Done editing").performClick()
        compose.runOnIdle { vm.saveSignature("Initials",listOf(listOf(InkPoint(0f,0f),InkPoint(1f,1f))),3f) }
        compose.runOnIdle { insertionView=pageEditor().canvas.viewport()!!; insertionScale=pageEditor().canvas.pageScale() }
        compose.onNodeWithText("Sign").performClick()
        compose.onNodeWithText("Insert").performClick()
        assertCentered()
        compose.runOnIdle {
            val canvas=pageEditor().canvas; val signature=vm.draft!!.marks.last(); val b=canvas.screenBounds(signature)
            assertTrue(b.width()<=canvas.width*.5f+.01f)
            assertTrue(b.left>=canvas.width*.25f-.01f); assertTrue(b.right<=canvas.width*.75f+.01f)
            assertEquals(3f,signature.width/signature.height,.001f)
        }
        compose.runOnIdle { assertEquals(insertionView.centerX,pageEditor().canvas.viewport()!!.centerX,.01f); assertEquals(insertionView.centerY,pageEditor().canvas.viewport()!!.centerY,.01f); vm.deleteSignature(vm.signatures.single { it.name=="Initials" }) }
    }
    @Test fun quickStylesAndFineNudgesSaveAndUndo() {
        val file=File(compose.activity.cacheDir,"quick-tools.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        lateinit var vm: EditorModel
        compose.runOnUiThread { vm=ViewModelProvider(compose.activity)[EditorModel::class.java]; vm.import(Uri.fromFile(file)) }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithContentDescription("Open page 1").performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithText("Shape").performClick(); compose.onNodeWithContentDescription("Square").performClick()
        compose.onNodeWithContentDescription("Quick color").performClick()
        compose.onNodeWithContentDescription("Quick picker tray").assertIsDisplayed()
        compose.onNodeWithContentDescription("Quick #2454B5").performClick()
        assertEquals(0xff2454b5.toInt(),vm.draft!!.marks.last().color)
        compose.onNodeWithContentDescription("Quick stroke width").performClick()
        compose.onNodeWithText("5 pt").performClick()
        assertEquals(5f,vm.draft!!.marks.last().strokeWidth,.001f)
        val initial=vm.draft!!.marks.last()
        var scale=1f
        compose.runOnIdle { pageEditor().canvas.restoreViewport(PageViewport(3f,300f,400f)); scale=pageEditor().canvas.pageScale() }
        compose.onNodeWithContentDescription("Nudge right").performClick()
        assertEquals(initial.x+1f/scale,vm.draft!!.marks.last().x,.001f)
        compose.onNodeWithText("5 px").performClick(); compose.onNodeWithContentDescription("Nudge down").performClick()
        assertEquals(initial.y+5f/scale,vm.draft!!.marks.last().y,.001f)
        compose.onNodeWithContentDescription("Undo").performClick()
        assertEquals(initial.y,vm.draft!!.marks.last().y,.001f)
        compose.onNodeWithText("Shape").performClick(); compose.onNodeWithContentDescription("Circle").performClick()
        assertEquals(0xff2454b5.toInt(),vm.draft!!.marks.last().color)
        assertEquals(5f,vm.draft!!.marks.last().strokeWidth,.001f)
        assertEquals(vm.draft,vm.files.drafts().single { it.id==vm.draft!!.id })
    }
    @Test fun inlineQuickStylesKeepInputAndHideExtraToolbars() {
        val file=File(compose.activity.cacheDir,"keyboard-tools.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        lateinit var vm: EditorModel
        compose.runOnUiThread { vm=ViewModelProvider(compose.activity)[EditorModel::class.java]; vm.import(Uri.fromFile(file)) }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithContentDescription("Open page 1").performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithContentDescription("Nudge right").assertDoesNotExist()
        compose.onNodeWithContentDescription("Fit page").assertDoesNotExist()
        val scale=compose.runOnIdle { pageEditor().canvas.pageScale() }
        compose.onNodeWithText("Text").performClick(); compose.onNodeWithText("Blank text").performClick()
        val input=compose.runOnIdle { pageEditor().activeInput!!.also { it.setText("Hello"); it.setSelection(2) } }
        listOf("Text","Shape","Sign","Doodle").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.onNodeWithContentDescription("Nudge right").assertDoesNotExist()
        compose.onNodeWithContentDescription("Quick color").performClick()
        compose.onNodeWithContentDescription("Quick #2454B5").performClick()
        compose.onNodeWithContentDescription("Quick text size").performClick()
        compose.onNodeWithText("24 pt").performClick()
        compose.runOnIdle {
            assertSame(input,pageEditor().activeInput); assertTrue(input.hasFocus()); assertEquals(2,input.selectionStart)
            assertEquals(scale,pageEditor().canvas.pageScale(),.001f)
            assertEquals(24f,vm.draft!!.marks.last().size,.001f)
            assertEquals(0xff2454b5.toInt(),input.currentTextColor)
        }
        compose.onNodeWithContentDescription("Quick color").performClick()
        compose.onNodeWithText("Custom").performScrollTo().performClick()
        compose.onNodeWithText("Hex (RRGGBB or RRGGBBAA)").performScrollTo().performTextReplacement("88000080")
        compose.onNodeWithText("Apply color").performClick()
        compose.runOnIdle { assertSame(input,pageEditor().activeInput); assertEquals(2,input.selectionStart); assertEquals(0x80880000.toInt(),input.currentTextColor) }
        compose.onNodeWithContentDescription("Done editing").performClick()
        compose.onNodeWithText("Doodle").assertIsDisplayed()
        compose.onNodeWithContentDescription("Nudge right").assertIsDisplayed()
        compose.onNodeWithContentDescription("Quick color").performClick(); compose.onNodeWithContentDescription("Quick transparent").performClick()
        compose.onNodeWithText("Doodle").performClick()
        compose.runOnIdle { assertTrue(android.graphics.Color.alpha(pageEditor().canvas.defaultColor)>0) }
        compose.onNodeWithContentDescription("Quick color").performClick()
        compose.onNodeWithContentDescription("Quick transparent").assertDoesNotExist()
    }
    private fun pageEditor(): PageEditor {
        fun find(view: View): PageEditor? {
            if(view is PageEditor) return view
            if(view is ViewGroup) for(i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
            return null
        }
        return find(compose.activity.window.decorView)!!
    }
    private fun tapText(mark: Mark) {
        val canvas=pageEditor().canvas; val b=canvas.screenBounds(mark)
        listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP).forEach { action ->
            MotionEvent.obtain(0,0,action,b.centerX(),b.centerY(),0).let { canvas.onTouchEvent(it); it.recycle() }
        }
    }
    @Test fun visualShapePickerAndIndependentStyleControls() {
        val file=File(compose.activity.cacheDir,"shape-form.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        lateinit var vm: EditorModel
        compose.runOnUiThread { vm=ViewModelProvider(compose.activity)[EditorModel::class.java]; vm.import(Uri.fromFile(file)) }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithContentDescription("Open page 1").performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithText("Shape").performClick()
        compose.onNodeWithContentDescription("Circle").performClick()
        val oldHeight=vm.draft!!.marks.single().height
        compose.onNodeWithContentDescription("Edit style").performClick()
        val previewBounds=compose.onNodeWithContentDescription("Style preview").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("Dashed").performClick()
        compose.onNodeWithContentDescription("Stroke width").performSemanticsAction(SemanticsActions.SetProgress) { it(5f) }
        compose.onNodeWithText("Fill color").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Box width").assertDoesNotExist()
        compose.onNodeWithContentDescription("Box height").assertDoesNotExist()
        assertEquals(previewBounds,compose.onNodeWithContentDescription("Style preview").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription("Style preview").assertIsDisplayed()
        compose.onNodeWithText("Apply").performClick()
        val mark=vm.draft!!.marks.single()
        assertEquals("Dashed",mark.strokeStyle); assertEquals(5f,mark.strokeWidth,.01f)
        assertEquals(48f,mark.width,.01f); assertEquals(oldHeight,mark.height,.01f)
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
    }

    @Test fun lineArrowheadsAndDoodleWorkFromTheEditor() {
        val file=File(compose.activity.cacheDir,"drawing-form.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        lateinit var vm: EditorModel
        compose.runOnUiThread { vm=ViewModelProvider(compose.activity)[EditorModel::class.java]; vm.import(Uri.fromFile(file)) }
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithContentDescription("Open page 1").performClick()
        compose.waitUntil(20_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); !vm.busy }
        compose.onNodeWithText("Shape").performClick()
        compose.onNodeWithContentDescription("Oval").assertDoesNotExist()
        compose.onNodeWithContentDescription("Line").performClick()
        compose.onNodeWithContentDescription("Edit style").performClick()
        compose.onNodeWithContentDescription("Start arrowhead: Circle").performScrollTo().performClick()
        compose.onNodeWithContentDescription("End arrowhead: Triangle").performScrollTo().performClick()
        compose.onNodeWithText("Apply").performClick()
        assertEquals("Circle",vm.draft!!.marks.single().startArrow); assertEquals("Triangle",vm.draft!!.marks.single().endArrow)
        compose.onNodeWithText("Doodle").performClick()
        compose.runOnIdle {
            val canvas=pageEditor().canvas
            val b=canvas.screenBounds(Mark(x=100f,y=220f,width=100f,height=60f))
            fun event(action: Int,x: Float,y: Float) { MotionEvent.obtain(0,0,action,x,y,0).let { canvas.onTouchEvent(it); it.recycle() } }
            event(MotionEvent.ACTION_DOWN,b.left,b.top); event(MotionEvent.ACTION_MOVE,b.centerX(),b.bottom); event(MotionEvent.ACTION_UP,b.right,b.top)
            event(MotionEvent.ACTION_DOWN,b.right+10,b.top); event(MotionEvent.ACTION_UP,b.right+10,b.top)
        }
        assertEquals(2,vm.draft!!.marks.size); assertEquals(2,vm.draft!!.marks.last().strokes.size)
        compose.onNodeWithContentDescription("Undo").performClick()
        assertEquals(1,vm.draft!!.marks.last().strokes.size)
        compose.onNodeWithContentDescription("Redo").performClick()
        assertEquals(2,vm.draft!!.marks.last().strokes.size)
        compose.onNodeWithContentDescription("Finish doodle").performClick()
        compose.runOnIdle { assertFalse(pageEditor().canvas.drawingMode) }
        assertEquals(vm.draft,vm.files.drafts().single { it.id==vm.draft!!.id })
    }

}
