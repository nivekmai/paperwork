package com.nivek.paperwork

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Keep the page tall in wide windows; rails scroll independently on short displays. */
@Composable fun EditorWorkspace(
    landscape: Boolean,
    navigation: @Composable ()->Unit,
    nudge: @Composable ()->Unit,
    actions: @Composable ()->Unit,
    insertion: @Composable ()->Unit,
    page: @Composable (Modifier)->Unit
) {
    if(landscape) Row(Modifier.fillMaxSize()) {
        Surface(color=MaterialTheme.colorScheme.surface,modifier=Modifier.width(104.dp).fillMaxHeight().testTag("editor-left-rail")) {
            Column(Modifier.verticalScroll(rememberScrollState()),horizontalAlignment=Alignment.CenterHorizontally) {
                navigation(); HorizontalDivider(); insertion()
            }
        }
        page(Modifier.weight(1f).fillMaxHeight().testTag("editor-page"))
        Surface(color=MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.width(104.dp).fillMaxHeight().testTag("editor-right-rail")) {
            Column(Modifier.verticalScroll(rememberScrollState()),horizontalAlignment=Alignment.CenterHorizontally) {
                actions(); nudge()
            }
        }
    } else Column(Modifier.fillMaxSize()) {
        navigation(); nudge()
        page(Modifier.fillMaxWidth().weight(1f).testTag("editor-page"))
        actions(); insertion()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun EditorActionGroup(landscape: Boolean,content: @Composable ()->Unit) {
    Surface(color=MaterialTheme.colorScheme.surfaceVariant,shadowElevation=4.dp,modifier=Modifier.fillMaxWidth()) {
        if(landscape) FlowRow(Modifier.fillMaxWidth().padding(vertical=4.dp),maxItemsInEachRow=2,
            horizontalArrangement=Arrangement.Center,itemVerticalAlignment=Alignment.CenterVertically) { content() }
        else BoxWithConstraints(Modifier.fillMaxWidth()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).widthIn(min=maxWidth).padding(horizontal=8.dp),
                horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) { content() }
        }
    }
}

@Composable fun StyleEditorLayout(landscape: Boolean,preview: @Composable ()->Unit,controls: @Composable ()->Unit,buttons: @Composable ()->Unit) {
    if(landscape) Row(Modifier.padding(12.dp),horizontalArrangement=Arrangement.spacedBy(16.dp)) {
        Column(Modifier.width(232.dp).verticalScroll(rememberScrollState())) { preview(); buttons() }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) { controls() }
    } else Column(Modifier.padding(20.dp)) {
        preview()
        Column(Modifier.weight(1f,false).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) { controls() }
        buttons()
    }
}
