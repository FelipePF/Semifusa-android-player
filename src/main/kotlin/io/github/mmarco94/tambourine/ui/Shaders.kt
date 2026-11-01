package io.github.mmarco94.tambourine.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

@Language("AGSL")
private const val paperLikeShader = """
half4 main(float2 uv) {
    float noise1 = fract(sin(dot(uv, float2(0.012987, 0.056123))) * 12345.6789);
    float noise2 = fract(sin(dot(uv, float2(0.023654, 0.067456))) * 23456.7891);
    float noise3 = fract(sin(dot(uv, float2(0.034321, 0.078789))) * 34567.8912);
    return half4(noise1, noise2, noise3, 0.0);
}"""

private val paperLikeShaderBrush: ShaderBrush? by lazy {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        try {
            ShaderBrush(RuntimeShader(paperLikeShader))
        } catch (_: Throwable) {
            null
        }
    } else {
        null
    }
}

@Composable
fun Modifier.paperNoise(strength: Float = 0.05f, baseBgColor: Color = Color.Transparent): Modifier {
    val brush = paperLikeShaderBrush
    return drawWithContent {
        drawContent()
        drawRect(baseBgColor)
        if (brush != null && strength > 0f) {
            drawRect(brush, alpha = strength)
        }
    }
}
