package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.UyghurAtlasBorderStrip
import com.example.ui.components.UyghurOrnamentDivider
import com.example.ui.components.uyghurGirihBackdrop
import kotlinx.coroutines.delay
import kotlin.random.Random

data class UyghurWisdomQuote(
    val text: String,
    val source: String
)

object UyghurWisdomCatalog {
    val quotes: List<UyghurWisdomQuote> = listOf(
        UyghurWisdomQuote(
            text = "بىرلىك بولسا تىرىكلىك بولۇر، ئىتتىپاقلىق بولسا كۈچ بولۇر.",
            source = "ئۇيغۇر خەلق ھېكمىتى"
        ),
        UyghurWisdomQuote(
            text = "ئىلىم — ئىنساننىڭ قانىتى، مەرىپەت — خەلقنىڭ چىرىغىدۇر.",
            source = "يۈسۈپ خاس ھاجىپ روھىدىن"
        ),
        UyghurWisdomQuote(
            text = "تىل بىلەن دىل بىر بولسا، يىراق يوللار يېقىن بولۇر.",
            source = "ئۇيغۇر خەلق ماقالىسى"
        ),
        UyghurWisdomQuote(
            text = "ئۆملۈك — ئۆلمەس كۈچ، بىرلىك — يېڭىلمەس قورغاندۇر.",
            source = "ئۇيغۇر ھېكمەتلىرىدىن"
        ),
        UyghurWisdomQuote(
            text = "سۆز ئەقىلنىڭ ئەينىكى، مەسلىھەت ئىشنىڭ ئاچقۇچىدۇر.",
            source = "زېرەك ھېكمەتلىرىدىن"
        )
    )
}

@Composable
fun WelcomeScreen(
    isDarkMode: Boolean,
    onToggleTheme: () -> Unit,
    onContinue: () -> Unit
) {
    var quoteIndex by remember { mutableIntStateOf(Random.nextInt(UyghurWisdomCatalog.quotes.size)) }
    var autoAdvanceEnabled by remember { mutableStateOf(true) }
    var progress by remember { mutableFloatStateOf(0f) }

    val density = LocalDensity.current
    val floatRangePx = with(density) { 13.dp.toPx() }

    val infiniteTransition = rememberInfiniteTransition(label = "welcome_float")
    val floatOffset by infiniteTransition.animateFloat(
        initialValue = -floatRangePx,
        targetValue = floatRangePx,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "logo_float_y"
    )
    val floatScale by infiniteTransition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "logo_float_scale"
    )
    val haloAlpha by infiniteTransition.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.52f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "logo_halo_alpha"
    )

    LaunchedEffect(autoAdvanceEnabled) {
        if (!autoAdvanceEnabled) return@LaunchedEffect
        val totalSteps = 76
        for (i in 1..totalSteps) {
            delay(50L)
            progress = i / totalSteps.toFloat()
        }
        onContinue()
    }

    val currentQuote = UyghurWisdomCatalog.quotes[quoteIndex % UyghurWisdomCatalog.quotes.size]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .uyghurGirihBackdrop(
                primaryAccent = MaterialTheme.colorScheme.primary,
                goldAccent = MaterialTheme.colorScheme.secondary,
                alphaFactor = if (isDarkMode) 0.09f else 0.10f
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Atlas ribbon & Day/Night switch
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                UyghurAtlasBorderStrip()
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.border(
                            1.dp,
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f),
                            RoundedCornerShape(50)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.brand_group),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        modifier = Modifier.border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            CircleShape
                        )
                    ) {
                        IconButton(
                            onClick = onToggleTheme,
                            modifier = Modifier.testTag("welcome_theme_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (isDarkMode) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                contentDescription = if (isDarkMode) "كۈندۈزلۈك ھالەتكە ئالماشتۇرۇش" else "كېچىلىك ھالەتكە ئالماشتۇرۇش",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }

            // Centerpiece: Gently floating Image 1 + Welcome title + Uyghur Wisdom Quote
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(210.dp)
                ) {
                    // Luminous ambient halo
                    Box(
                        modifier = Modifier
                            .size(196.dp)
                            .graphicsLayer {
                                translationY = floatOffset * 0.45f
                                scaleX = floatScale
                                scaleY = floatScale
                            }
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = haloAlpha),
                                        MaterialTheme.colorScheme.secondary.copy(alpha = haloAlpha * 0.4f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )

                    // Floating Image 1 Emblem
                    Image(
                        painter = painterResource(id = R.drawable.ic_zerek_app_logo),
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(156.dp)
                            .graphicsLayer {
                                translationY = floatOffset
                                scaleX = floatScale
                                scaleY = floatScale
                            }
                            .shadow(
                                elevation = 18.dp,
                                shape = RoundedCornerShape(34.dp),
                                ambientColor = MaterialTheme.colorScheme.primary,
                                spotColor = MaterialTheme.colorScheme.primary
                            )
                            .clip(RoundedCornerShape(34.dp))
                            .testTag("welcome_floating_logo")
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = "زېرەك يىغىنغا خۇش كەپسىز",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "ئىشەنچلىك، سۈزۈك ۋە ئەركىن ئۇيغۇرچە يىغىن دۇنياسى",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(16.dp))
                UyghurOrnamentDivider()
                Spacer(Modifier.height(14.dp))

                // Uyghur Wisdom Quote Card
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(24.dp),
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.5.dp,
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f),
                            RoundedCornerShape(24.dp)
                        )
                        .testTag("welcome_wisdom_card")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FormatQuote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "ھېكمەتلىك سۆز",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        AnimatedContent(
                            targetState = currentQuote,
                            transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(250)) },
                            label = "wisdom_quote_anim"
                        ) { quote ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "«${quote.text}»",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "— ${quote.source}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = {
                                autoAdvanceEnabled = false
                                quoteIndex = (quoteIndex + 1) % UyghurWisdomCatalog.quotes.size
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("next_wisdom_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("يەنە بىر ھېكمەتلىك سۆز")
                        }
                    }
                }
            }

            // Bottom progress & Continue CTA
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (autoAdvanceEnabled) {
                    LinearProgressIndicator(
                        progress = { progress },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                    Spacer(Modifier.height(14.dp))
                }

                Button(
                    onClick = onContinue,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("welcome_continue_button")
                ) {
                    Text(
                        text = "باشلاش",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null
                    )
                }

                Spacer(Modifier.height(12.dp))
                UyghurAtlasBorderStrip()
            }
        }
    }
}
