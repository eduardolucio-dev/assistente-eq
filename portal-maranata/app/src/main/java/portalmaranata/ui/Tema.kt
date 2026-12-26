package portalmaranata.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Paleta do site oficial da Igreja Cristã Maranata.
val Vermelho = Color(0xFFBB1626)
val VermelhoEscuro = Color(0xFF821A24)
private val RosaClaro = Color(0xFFFFE1E4)
private val Grafite = Color(0xFF192A3D)
private val Ardosia = Color(0xFF3A4F66)

private val claro = lightColorScheme(
    primary = Vermelho, onPrimary = Color.White, primaryContainer = RosaClaro, onPrimaryContainer = VermelhoEscuro,
    secondary = Ardosia, onSecondary = Color.White, secondaryContainer = RosaClaro, onSecondaryContainer = VermelhoEscuro,
    tertiary = Ardosia, background = Color(0xFFFAFBFC), onBackground = Grafite, surface = Color(0xFFFAFBFC), onSurface = Grafite,
    surfaceVariant = Color(0xFFF2F5F7), onSurfaceVariant = Ardosia, surfaceContainer = Color.White,
    surfaceContainerLow = Color.White, surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFF2F5F7),
    outline = Color(0xFF8593A3), outlineVariant = Color(0xFFE1E6EB),
)
private val escuro = darkColorScheme(
    primary = Color(0xFFFFB3B6), onPrimary = Color(0xFF5F0A14), primaryContainer = Color(0xFF7A1520), onPrimaryContainer = RosaClaro,
    secondary = Color(0xFFB6C6D8), secondaryContainer = Color(0xFF7A1520), onSecondaryContainer = RosaClaro,
    background = Color(0xFF141619), onBackground = Color(0xFFE6E9EC), surface = Color(0xFF141619), onSurface = Color(0xFFE6E9EC),
    surfaceVariant = Color(0xFF262B31), onSurfaceVariant = Color(0xFFB9C3CD), surfaceContainer = Color(0xFF1D2125),
    surfaceContainerLow = Color(0xFF1D2125), surfaceContainerHigh = Color(0xFF22272C), surfaceContainerHighest = Color(0xFF2A3036),
    outline = Color(0xFF8593A3), outlineVariant = Color(0xFF343B43),
)

@Composable
fun TemaPortal(conteudo: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) escuro else claro,
    shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp)),
    content = conteudo,
)
