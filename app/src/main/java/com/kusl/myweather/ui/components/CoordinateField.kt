package com.kusl.myweather.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.kusl.myweather.core.GeoPoint

@Composable
fun CoordinateField(
    text: String,
    onTextChange: (String) -> Unit,
    onDone: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier,
) {
    val point = GeoPoint.parse(text)
    OutlinedTextField(
        value = text,
        onValueChange = onTextChange,
        label = { Text("Latitude, longitude") },
        placeholder = { Text("36.85, -76.28") },
        supportingText = {
            Text(
                when {
                    text.isBlank() -> "Paste both numbers together. 36.85\u00B0 N, 76.28\u00B0 W works too."
                    point != null -> "Looks good: ${point.toDisplayString()}"
                    else -> "Needs a latitude from -90 to 90 and a longitude from -180 to 180."
                },
            )
        },
        isError = text.isNotBlank() && point == null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { point?.let(onDone) }),
        modifier = modifier.fillMaxWidth(),
    )
}
