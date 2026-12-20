package org.example.demo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.round

private fun ApproximationMode.isDarboux(): Boolean =
    this == ApproximationMode.DARBOUX_LOWER ||
        this == ApproximationMode.DARBOUX_UPPER ||
        this == ApproximationMode.DARBOUX_BOTH

private fun formatNumber(value: Double, decimals: Int = 6): String {
    if (value.isNaN() || value.isInfinite()) return value.toString()
    var factor = 1.0
    repeat(decimals) { factor *= 10.0 }
    return (round(value * factor) / factor).toString()
}

@Composable
fun App() {
    MaterialTheme {
        var clickButtonSettings by remember { mutableStateOf(false) }
        var clickApproximation by remember { mutableStateOf(false) }
        var showDarbouxDialog by remember { mutableStateOf(false) }

        val sizeInfo = remember {
            CoordinateConverter(xMin = -2.0, xMax = 2.0, yMin = -2.0, yMax = 2.0)
        }
        var approximationMode by remember { mutableStateOf(ApproximationMode.NONE) }
        var partitions by remember { mutableStateOf(100) }
        var samples by remember { mutableStateOf(100) }
        var useCoroutines by remember { mutableStateOf(true) }

        var darbouxResult by remember { mutableStateOf<DarbouxResult?>(null) }
        var sequentialTimeMs by remember { mutableStateOf<Double?>(null) }
        var concurrentTimeMs by remember { mutableStateOf<Double?>(null) }
        var isCalculating by remember { mutableStateOf(false) }
        var calculationJob by remember { mutableStateOf<Job?>(null) }

        var selectionZoomIn by remember { mutableStateOf(true) }
        var dragStart by remember { mutableStateOf<Offset?>(null) }
        var dragCurrent by remember { mutableStateOf<Offset?>(null) }
        var ctrlZoomOut by remember { mutableStateOf(false) }

        val scope = rememberCoroutineScope()

        fun runDarbouxCalculation() {
            calculationJob?.cancel()
            val xMin = minOf(sizeInfo.xMin, sizeInfo.xMax)
            val xMax = maxOf(sizeInfo.xMin, sizeInfo.xMax)
            if (xMax - xMin <= 0.0) return

            val n = partitions.coerceAtLeast(1)
            val s = samples.coerceAtLeast(1)

            calculationJob = scope.launch {
                isCalculating = true
                try {
                    if (useCoroutines) {
                        val concurrent = calculateDarbouxConcurrent(xMin, xMax, n, s)
                        val sequential = withContext(Dispatchers.Default) {
                            calculateDarbouxSequential(xMin, xMax, n, s)
                        }
                        darbouxResult = concurrent
                        concurrentTimeMs = concurrent.elapsedMillis
                        sequentialTimeMs = sequential.elapsedMillis
                    } else {
                        val sequential = withContext(Dispatchers.Default) {
                            calculateDarbouxSequential(xMin, xMax, n, s)
                        }
                        val concurrent = calculateDarbouxConcurrent(xMin, xMax, n, s)
                        darbouxResult = sequential
                        concurrentTimeMs = concurrent.elapsedMillis
                        sequentialTimeMs = sequential.elapsedMillis
                    }
                } finally {
                    isCalculating = false
                }
            }
        }

        LaunchedEffect(sizeInfo.xMin, sizeInfo.xMax) {
            if (approximationMode.isDarboux() && darbouxResult != null) {
                runDarbouxCalculation()
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.LightGray)
                    .pointerInput(sizeInfo) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull() ?: continue
                                if (event.type == PointerEventType.Scroll) {
                                    val delta = change.scrollDelta.y
                                    if (delta != 0f) {
                                        val factor = if (delta < 0f) 0.85 else 1.0 / 0.85
                                        sizeInfo.zoomAt(change.position, factor)
                                    }
                                } else if (change.scaleFactor != 1f) {
                                    sizeInfo.zoomAt(change.position, (1f / change.scaleFactor).toDouble())
                                }
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press || event.type == PointerEventType.Move) {
                                    ctrlZoomOut = event.keyboardModifiers.isCtrlPressed
                                }
                            }
                        }
                    }
                    .pointerInput(selectionZoomIn, sizeInfo) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                dragStart = offset
                                dragCurrent = offset
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                dragCurrent = change.position
                            },
                            onDragEnd = {
                                val start = dragStart
                                val end = dragCurrent
                                if (start != null && end != null) {
                                    sizeInfo.zoomToSelection(
                                        start = start,
                                        end = end,
                                        zoomIn = selectionZoomIn && !ctrlZoomOut,
                                    )
                                }
                                dragStart = null
                                dragCurrent = null
                                ctrlZoomOut = false
                            },
                            onDragCancel = {
                                dragStart = null
                                dragCurrent = null
                                ctrlZoomOut = false
                            },
                        )
                    },
            ) {
                sizeInfo.width = size.width
                sizeInfo.height = size.height

                drawAxis(drawScope = this, cc = sizeInfo)
                drawFunction(drawScope = this, sizeInfo = sizeInfo)

                when {
                    approximationMode.isDarboux() -> {
                        val result = darbouxResult
                        if (result != null) {
                            drawDarboux(
                                drawScope = this,
                                cc = sizeInfo,
                                result = result,
                                drawLower = approximationMode == ApproximationMode.DARBOUX_LOWER ||
                                    approximationMode == ApproximationMode.DARBOUX_BOTH,
                                drawUpper = approximationMode == ApproximationMode.DARBOUX_UPPER ||
                                    approximationMode == ApproximationMode.DARBOUX_BOTH,
                            )
                        }
                    }
                    approximationMode != ApproximationMode.NONE -> {
                        drawApproximation(
                            drawScope = this,
                            cc = sizeInfo,
                            partitions = partitions,
                            mode = approximationMode,
                        )
                    }
                }

                val start = dragStart
                val current = dragCurrent
                if (start != null && current != null) {
                    val isZoomOut = ctrlZoomOut || !selectionZoomIn
                    val selectionColor = if (isZoomOut) Color(0xFFD32F2F) else Color(0xFF1976D2)
                    val topLeft = Offset(minOf(start.x, current.x), minOf(start.y, current.y))
                    val rectSize = Size(abs(current.x - start.x), abs(current.y - start.y))
                    drawRect(color = selectionColor.copy(alpha = 0.15f), topLeft = topLeft, size = rectSize)
                    drawRect(color = selectionColor, topLeft = topLeft, size = rectSize, style = Stroke(width = 2f))
                }
            }

            Box(modifier = Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.TopEnd) {
                Column(horizontalAlignment = Alignment.End) {
                    Button(onClick = {
                        clickButtonSettings = !clickButtonSettings
                        clickApproximation = false
                    }) {
                        Text("Настройки")
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(onClick = {
                        clickApproximation = !clickApproximation
                        clickButtonSettings = false
                    }) {
                        Text("График")
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(onClick = {
                        showDarbouxDialog = true
                        clickButtonSettings = false
                        clickApproximation = false
                    }) {
                        Text("Суммы Дарбу")
                    }
                }
            }

            if (clickButtonSettings) {
                Card(modifier = Modifier.align(Alignment.TopStart).padding(16.dp)) {
                    changingXY(sizeInfo)
                }
            }

            if (clickApproximation) {
                Card(modifier = Modifier.align(Alignment.TopStart).padding(16.dp)) {
                    ApproximationPanel(
                        mode = approximationMode,
                        onModeChange = { approximationMode = it },
                        partitions = partitions,
                        onPartitionsChange = { partitions = it },
                    )
                }
            }

            Card(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = {
                                sizeInfo.zoomAt(Offset(sizeInfo.width / 2f, sizeInfo.height / 2f), 1.25)
                            },
                        ) {
                            Text("-")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                sizeInfo.zoomAt(Offset(sizeInfo.width / 2f, sizeInfo.height / 2f), 0.8)
                            },
                        ) {
                            Text("+")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = { sizeInfo.resetViewport() }) {
                            Text("Сбросить масштаб")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = selectionZoomIn,
                            onClick = { selectionZoomIn = true },
                        )
                        Text("Рамка: приближение")
                        Spacer(modifier = Modifier.width(12.dp))
                        RadioButton(
                            selected = !selectionZoomIn,
                            onClick = { selectionZoomIn = false },
                        )
                        Text("Рамка: отдаление")
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Колесико мыши — зум к курсору · ЛКМ — выделить область · Ctrl + ЛКМ — отдалить",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.DarkGray,
                    )
                }
            }

            if (showDarbouxDialog) {
                DarbouxDialog(
                    currentMode = approximationMode,
                    partitions = partitions,
                    samples = samples,
                    useCoroutines = useCoroutines,
                    result = darbouxResult,
                    sequentialTimeMs = sequentialTimeMs,
                    concurrentTimeMs = concurrentTimeMs,
                    isCalculating = isCalculating,
                    onCalculate = { mode, n, s, coroutines ->
                        approximationMode = mode
                        partitions = n
                        samples = s
                        useCoroutines = coroutines
                        if (mode == ApproximationMode.NONE) {
                            darbouxResult = null
                        } else {
                            runDarbouxCalculation()
                        }
                    },
                    onDismiss = { showDarbouxDialog = false },
                )
            }
        }
    }
}

@Composable
fun changingXY(sizeInfo: CoordinateConverter) {
    var lastChangedXorY by remember { mutableStateOf("X") }
    var xMinText by remember(sizeInfo.xMin) { mutableStateOf(sizeInfo.xMin.toString()) }
    var xMaxText by remember(sizeInfo.xMax) { mutableStateOf(sizeInfo.xMax.toString()) }
    var yMinText by remember(sizeInfo.yMin) { mutableStateOf(sizeInfo.yMin.toString()) }
    var yMaxText by remember(sizeInfo.yMax) { mutableStateOf(sizeInfo.yMax.toString()) }

    Column(modifier = Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = xMinText,
                onValueChange = {
                    xMinText = it
                    it.toDoubleOrNull()?.let { value ->
                        sizeInfo.xMin = value
                        lastChangedXorY = "X"
                    }
                },
                label = { Text("x min") },
                modifier = Modifier.widthIn(min = 100.dp),
            )
            Text(text = " <= x <= ", modifier = Modifier.padding(horizontal = 8.dp))
            OutlinedTextField(
                value = xMaxText,
                onValueChange = {
                    xMaxText = it
                    it.toDoubleOrNull()?.let { value ->
                        sizeInfo.xMax = value
                        lastChangedXorY = "X"
                    }
                },
                label = { Text("x max") },
                modifier = Modifier.widthIn(min = 100.dp),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = yMinText,
                onValueChange = {
                    yMinText = it
                    it.toDoubleOrNull()?.let { value ->
                        sizeInfo.yMin = value
                        lastChangedXorY = "Y"
                    }
                },
                label = { Text("y min") },
                modifier = Modifier.widthIn(min = 100.dp),
            )
            Text(text = " <= y <= ", modifier = Modifier.padding(horizontal = 8.dp))
            OutlinedTextField(
                value = yMaxText,
                onValueChange = {
                    yMaxText = it
                    it.toDoubleOrNull()?.let { value ->
                        sizeInfo.yMax = value
                        lastChangedXorY = "Y"
                    }
                },
                label = { Text("y max") },
                modifier = Modifier.widthIn(min = 100.dp),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Button(onClick = {
            if (lastChangedXorY == "X") sizeInfo.changeX() else sizeInfo.changeY()
        }) {
            Text(text = "Масштабировать квадрат")
        }
    }
}

@Composable
fun ApproximationPanel(
    mode: ApproximationMode,
    onModeChange: (ApproximationMode) -> Unit,
    partitions: Int,
    onPartitionsChange: (Int) -> Unit,
) {
    var partitionsText by remember(partitions) { mutableStateOf(partitions.toString()) }

    Column(modifier = Modifier.padding(16.dp).selectableGroup()) {
        val options = listOf(
            ApproximationMode.LEFT to "Левые прямоугольники",
            ApproximationMode.CENTER to "Центральные прямоугольники",
            ApproximationMode.RIGHT to "Правые прямоугольники",
            ApproximationMode.TRAPEZOID to "Трапеции",
            ApproximationMode.NONE to "Ничего",
        )
        options.forEach { (optionMode, title) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(
                    selected = mode == optionMode,
                    onClick = { onModeChange(optionMode) },
                )
                Text(text = title)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = partitionsText,
            onValueChange = {
                partitionsText = it
                it.toIntOrNull()?.takeIf { n -> n > 0 }?.let(onPartitionsChange)
            },
            label = { Text("Число разбиений n") },
        )
    }
}

@Composable
fun DarbouxDialog(
    currentMode: ApproximationMode,
    partitions: Int,
    samples: Int,
    useCoroutines: Boolean,
    result: DarbouxResult?,
    sequentialTimeMs: Double?,
    concurrentTimeMs: Double?,
    isCalculating: Boolean,
    onCalculate: (ApproximationMode, Int, Int, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedMode by remember {
        mutableStateOf(if (currentMode.isDarboux()) currentMode else ApproximationMode.DARBOUX_BOTH)
    }
    var partitionsText by remember { mutableStateOf(partitions.toString()) }
    var samplesText by remember { mutableStateOf(samples.toString()) }
    var withCoroutines by remember { mutableStateOf(useCoroutines) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Card(modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(text = "Суммы Дарбу", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(12.dp))

                Text(text = "Что добавить на рисунок:", style = MaterialTheme.typography.titleSmall)
                Column(modifier = Modifier.selectableGroup()) {
                    val drawOptions = listOf(
                        ApproximationMode.DARBOUX_LOWER to "Нижнюю сумму Дарбу (зелёный)",
                        ApproximationMode.DARBOUX_UPPER to "Верхнюю сумму Дарбу (красный)",
                        ApproximationMode.DARBOUX_BOTH to "Обе суммы Дарбу",
                        ApproximationMode.NONE to "Ничего (убрать рисунок)",
                    )
                    drawOptions.forEach { (mode, title) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = selectedMode == mode,
                                onClick = { selectedMode = mode },
                            )
                            Text(text = title)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = partitionsText,
                    onValueChange = { partitionsText = it },
                    label = { Text("Число разбиений n на [xMin; xMax]") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = samplesText,
                    onValueChange = { samplesText = it },
                    label = { Text("Точек поиска min/max на каждом отрезке") },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(text = "Режим расчёта:", style = MaterialTheme.typography.titleSmall)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.selectableGroup(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = !withCoroutines,
                            onClick = { withCoroutines = false },
                        )
                        Text(text = "Без корутин")
                    }
                    Spacer(modifier = Modifier.widthIn(min = 16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = withCoroutines,
                            onClick = { withCoroutines = true },
                        )
                        Text(text = "С корутинами")
                    }
                }

                errorMessage?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = it, color = MaterialTheme.colorScheme.error)
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        enabled = !isCalculating,
                        onClick = {
                            val n = partitionsText.toIntOrNull()
                            val s = samplesText.toIntOrNull()
                            when {
                                n == null || n < 1 -> errorMessage = "Число разбиений n должно быть целым числом >= 1"
                                s == null || s < 1 -> errorMessage = "Число точек должно быть целым числом >= 1"
                                else -> {
                                    errorMessage = null
                                    onCalculate(selectedMode, n, s, withCoroutines)
                                }
                            }
                        },
                    ) {
                        Text(text = if (isCalculating) "Считаю..." else "Рассчитать и построить")
                    }
                    if (isCalculating) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }

                if (result != null && selectedMode != ApproximationMode.NONE) {
                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "Результат (${if (withCoroutines) "с корутинами" else "без корутин"}):",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Шаг разбиения h = ${formatNumber(result.dx)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Нижняя сумма Дарбу: ${formatNumber(result.lowerSum)}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color(0xFF2E7D32),
                    )
                    Text(
                        text = "Верхняя сумма Дарбу: ${formatNumber(result.upperSum)}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color(0xFFC62828),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Время без корутин: ${sequentialTimeMs?.let { "${formatNumber(it, 3)} мс" } ?: "—"}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Время с корутинами: ${concurrentTimeMs?.let { "${formatNumber(it, 3)} мс" } ?: "—"}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("Закрыть")
                    }
                }
            }
        }
    }
}
