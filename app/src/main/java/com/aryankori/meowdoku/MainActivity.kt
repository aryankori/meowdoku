package com.aryankori.meowdoku

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sharedUri = intent?.takeIf { it.action == Intent.ACTION_SEND }
            ?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        setContent { MeowdokuApp(sharedUri) }
    }
}

@Composable
private fun MeowdokuApp(initialUri: Uri?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        pendingBitmap = try {
            uri?.let { context.contentResolver.openInputStream(it)?.use(BitmapFactory::decodeStream) }
        } catch (_: Exception) { null }
    }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var status by remember { mutableStateOf("Import a Meowdoku screenshot to solve it.") }
    var detected by remember { mutableStateOf<ImageDetector.DetectedBoard?>(null) }
    var solved by remember { mutableStateOf<SolveResult?>(null) }
    var solving by remember { mutableStateOf(false) }

    LaunchedEffect(initialUri) {
        initialUri?.let { uri ->
            bitmap = try {
                context.contentResolver.openInputStream(uri)?.use(BitmapFactory::decodeStream)
            } catch (_: Exception) { null }
            if (bitmap != null) status = "Screenshot imported. Tap Solve."
        }
    }

    LaunchedEffect(pendingBitmap) {
        pendingBitmap?.let {
            bitmap = it
            detected = null
            solved = null
            status = "Screenshot imported. Tap Solve."
        }
    }

    fun solveCurrent() {
        val current = bitmap ?: return
        if (solving) return
        solving = true
        status = "Detecting board…"
        scope.launch {
            try {
                val (board, result) = withContext(Dispatchers.Default) {
                    val board = ImageDetector().detect(current)
                    board to Solver(board.puzzle).solve()
                }
                detected = board
                solved = result
                status = "Solved ${board.puzzle.size}×${board.puzzle.size} board"
            } catch (e: Exception) {
                detected = null
                solved = null
                status = "Could not solve: ${e.message ?: "unknown error"}"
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
                        detected?.let { board ->
                            solved?.let { result ->
                                SolutionOverlay(board.centers, result.solution, bmp.width, bmp.height)
                            }
                        }
                    }
                }
            }

            solved?.let { result ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Solution", style = MaterialTheme.typography.titleMedium)
                        Text("${result.solution.size} cats • ${result.nodes} search nodes • ${if (result.unique) "unique" else "multiple solutions"}")
                        Spacer(Modifier.height(6.dp))
                        Text(
                            result.solution
                                .sortedWith(compareBy<Coord> { it.row }.thenBy { it.col })
                                .joinToString("\n") { "Row ${it.row + 1}, column ${it.col + 1}" },
                        )
                    }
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
