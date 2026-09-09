package com.aryankori.meowdoku

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_SCREENSHOT_DIMENSION = 2200
private const val AUTO_REVIEW_CONFIDENCE = 0.70f
private const val AUTO_REVIEW_CELL_CONFIDENCE = 0.55f

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sharedUri = when {
            intent?.action != Intent.ACTION_SEND -> null
            Build.VERSION.SDK_INT >= 33 -> intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else -> @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        setContent { MeowdokuApp(sharedUri) }
    }
}

@Composable
private fun MeowdokuApp(initialUri: Uri?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        pendingBitmap = uri?.let { decodeScreenshot(context, it) }
    }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var status by remember { mutableStateOf("Import a Meowdoku screenshot to solve it.") }
    var detected by remember { mutableStateOf<ImageDetector.DetectedBoard?>(null) }
    var solved by remember { mutableStateOf<SolveResult?>(null) }
    var solving by remember { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf(false) }

    LaunchedEffect(initialUri) {
        initialUri?.let { uri ->
            bitmap = decodeScreenshot(context, uri)
            status = if (bitmap != null) "Screenshot imported. Tap Solve." else "Could not read the shared screenshot."
        }
    }

    LaunchedEffect(pendingBitmap) {
        pendingBitmap?.let {
            bitmap = it
            detected = null
            solved = null
            reviewing = false
            status = "Screenshot imported. Tap Solve."
        }
    }

    fun solveCurrent() {
        val current = bitmap ?: return
        if (solving) return
        solving = true
        reviewing = false
        status = "Detecting board…"
        scope.launch {
            try {
                val board = withContext(Dispatchers.Default) { ImageDetector().detect(current) }
                detected = board
                status = "Board detected: ${board.puzzle.size}×${board.puzzle.size}. Solving…"
                try {
                    val result = withContext(Dispatchers.Default) { Solver(board.puzzle).solve() }
                    solved = result
                    val minCellConfidence = board.cellConfidence.flatten().minOrNull() ?: board.confidence
                    val needsReview = board.confidence < AUTO_REVIEW_CONFIDENCE || minCellConfidence < AUTO_REVIEW_CELL_CONFIDENCE
                    reviewing = needsReview
                    status = if (needsReview) {
                        "Solved, but recognition confidence is low. Review the detected cells before using the guide."
                    } else {
                        "Solved ${board.puzzle.size}×${board.puzzle.size} board"
                    }
                } catch (e: Exception) {
                    solved = null
                    reviewing = true
                    status = "Detected the board, but solving failed. Review the marked cells."
                }
            } catch (e: Exception) {
                detected = null
                solved = null
                status = "Could not detect board: ${e.message ?: "unknown error"}"
            } finally {
                solving = false
            }
        }
    }

    fun toggleCell(cell: Coord) {
        val board = detected ?: return
        if (solving) return
        val cats = board.puzzle.cats.toMutableSet()
        val blocked = board.puzzle.blocked.toMutableSet()
        when {
            cell in cats -> { cats.remove(cell); blocked.add(cell) }
            cell in blocked -> blocked.remove(cell)
            else -> cats.add(cell)
        }

        val candidateBoard = board.copy(puzzle = Puzzle(board.puzzle.regions, cats, blocked))
        detected = candidateBoard
        solved = null
        solving = true
        reviewing = true
        status = "Checking correction…"
        scope.launch {
            try {
                val result = withContext(Dispatchers.Default) { Solver(candidateBoard.puzzle).solve() }
                solved = result
                status = "Board corrected and re-solved"
            } catch (e: Exception) {
                detected = board
                solved = try {
                    withContext(Dispatchers.Default) { Solver(board.puzzle).solve() }
                } catch (_: Exception) { null }
                status = "Correction rejected: ${e.message ?: "invalid board"}"
            } finally {
                solving = false
            }
        }
    }

    MaterialTheme {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Meowdoku Solver", style = MaterialTheme.typography.headlineMedium)
            Text("Screenshot → board recognition → exact constraint solution")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { chooser.launch("image/*") }, enabled = !solving) {
                    Text("Choose screenshot")
                }
                Button(onClick = ::solveCurrent, enabled = bitmap != null && !solving) {
                    Text(if (solving) "Solving…" else "Solve")
                }
            }
            Text(status)

            bitmap?.let { bmp ->
                Card {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height.toFloat()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            bmp.asImageBitmap(),
                            contentDescription = "Meowdoku screenshot",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                        )
                        if (!reviewing) {
                            detected?.let { board ->
                                solved?.let { result ->
                                    val missing = result.solution - board.puzzle.cats
                                    SolutionOverlay(board.centers, missing, bmp.width, bmp.height)
                                }
                            }
                        }
                    }
                }
            }

            detected?.let { board ->
                val minCellConfidence = board.cellConfidence.flatten().minOrNull() ?: board.confidence
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Recognition", style = MaterialTheme.typography.titleMedium)
                        Text("${board.puzzle.size}×${board.puzzle.size} • overall ${(board.confidence * 100).toInt()}% • weakest cell ${(minCellConfidence * 100).toInt()}%")
                        Text("${board.puzzle.cats.size} existing cats • ${board.puzzle.blocked.size} X marks")
                        if (board.confidence < AUTO_REVIEW_CONFIDENCE || minCellConfidence < AUTO_REVIEW_CELL_CONFIDENCE) {
                            Text("Low-confidence recognition detected. Review the cells before using the tap guide.")
                        }
                        Button(onClick = { reviewing = !reviewing }, enabled = !solving) {
                            Text(if (reviewing) "Finish review" else "Review / correct cells")
                        }
                        if (reviewing) {
                            Text("Tap a cell to cycle: empty → cat → X → empty")
                            BoardReview(board.puzzle, !solving, ::toggleCell)
                        }
                    }
                }
            }

            solved?.let { result ->
                detected?.let { board ->
                    val missing = result.solution - board.puzzle.cats
                    if (!reviewing) {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Tap guide", style = MaterialTheme.typography.titleMedium)
                                if (missing.isEmpty()) {
                                    Text("Puzzle already has all required cats.")
                                } else {
                                    Text("Place ${missing.size} new cats in row/column order:")
                                    missing
                                        .sortedWith(compareBy<Coord> { it.row }.thenBy { it.col })
                                        .forEachIndexed { index, cell ->
                                            Text("${index + 1}. Row ${cell.row + 1}, column ${cell.col + 1}")
                                        }
                                }
                            }
                        }
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Solution", style = MaterialTheme.typography.titleMedium)
                            Text("${result.solution.size} total cats • ${result.nodes} search nodes • ${if (result.unique) "unique" else "multiple solutions"}")
                        }
                    }
                }
            }
        }
    }
}

private fun decodeScreenshot(context: Context, uri: Uri): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > MAX_SCREENSHOT_DIMENSION) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null

        val maxDim = maxOf(decoded.width, decoded.height)
        if (maxDim <= MAX_SCREENSHOT_DIMENSION) decoded
        else {
            val scale = MAX_SCREENSHOT_DIMENSION.toFloat() / maxDim
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true,
            ).also { if (it !== decoded) decoded.recycle() }
        }
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun BoardReview(puzzle: Puzzle, enabled: Boolean, onCellClick: (Coord) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (r in 0 until puzzle.size) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (c in 0 until puzzle.size) {
                    val cell = Coord(r, c)
                    val label = when {
                        cell in puzzle.cats -> "🐱"
                        cell in puzzle.blocked -> "X"
                        else -> "·"
                    }
                    Button(
                        onClick = { onCellClick(cell) },
                        enabled = enabled,
                        modifier = Modifier.weight(1f).height(42.dp),
                        contentPadding = PaddingValues(0.dp),
                    ) { Text(label) }
                }
            }
        }
    }
}

@Composable
private fun SolutionOverlay(
    centers: List<List<Pair<Float, Float>>>,
    solution: Set<Coord>,
    imageWidth: Int,
    imageHeight: Int,
) {
    Canvas(Modifier.fillMaxSize()) {
        val sx = size.width / imageWidth
        val sy = size.height / imageHeight
        val radius = minOf(size.width, size.height) * .026f
        for (cell in solution) {
            val point = centers[cell.row][cell.col]
            val x = point.first * sx
            val y = point.second * sy
            drawCircle(Color.Red, radius = radius, center = Offset(x, y), style = Stroke(width = 5f))
            drawCircle(Color.Red, radius = radius * .22f, center = Offset(x, y))
        }
    }
}
