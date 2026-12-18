@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

import androidx.compose.foundation.layout.size
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Indicador de carga M3 Expressive: formas que se transforman entre sí.
 * De 32 dp en adelante se dibuja con contenedor; en tamaños pequeños (botones, filas) va sin contenedor.
 */
@Composable
fun LoadingShapes(size: Dp = 56.dp, modifier: Modifier = Modifier) {
    if (size >= 32.dp) ContainedLoadingIndicator(modifier.size(size))
    else LoadingIndicator(modifier.size(size))
}
