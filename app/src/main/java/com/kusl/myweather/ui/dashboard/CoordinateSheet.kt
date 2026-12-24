package com.kusl.myweather.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kusl.myweather.core.GeoPoint
import com.kusl.myweather.ui.components.CoordinateField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoordinateSheet(onDismiss: () -> Unit, onPicked: (GeoPoint) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val point = GeoPoint.parse(text)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.imePadding().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Look up a place", style = MaterialTheme.typography.titleLarge)
            CoordinateField(text, onTextChange = { text = it }, onDone = onPicked)
            Button(
                onClick = { point?.let(onPicked) },
                enabled = point != null,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Show weather") }
        }
    }
}
