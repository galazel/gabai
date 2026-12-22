package com.example.myapplication.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.R
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.launch

private data class OnboardingPage(
    val image: Int,
    val title: String,
    val body: String,
    val imageScale: ContentScale = ContentScale.Crop
)

private val pages = listOf(
    OnboardingPage(
        R.drawable.onboarding_stay_connected,
        "Stay connected to your loved ones",
        "Keep track of shared locations and stay informed about your loved one's journey."
    ),
    OnboardingPage(
        R.drawable.journey,
        "Stay updated on their journey",
        "View shared locations, monitor planned destinations, and get arrival or missed-arrival notifications."
    ),
    OnboardingPage(
        R.drawable.app_logo,
        "Help is just a tap away",
        "Receive emergency alerts, reach your loved one, and respond when they need assistance.",
        imageScale = ContentScale.Fit
    )
)

@Composable
fun OnboardingScreen(
    onCreateAccount: () -> Unit,
    onSignIn: () -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val isLast = pagerState.currentPage == pages.lastIndex

    Column(
        Modifier
            .fillMaxSize()
            .background(Canvas)
            .systemBarsPadding()
            .padding(horizontal = Dimens.ScreenPadding)
    ) {
        // Skip jumps straight to the last page, where the account buttons live.
        Box(Modifier.fillMaxWidth().height(48.dp)) {
            if (!isLast) {
                TextButton(
                    onClick = { scope.launch { pagerState.animateScrollToPage(pages.lastIndex) } },
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) { Text("Skip", style = MaterialTheme.typography.labelMedium, color = InkMuted) }
            }
        }

        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { index ->
            val page = pages[index]
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.1f)
                        .clip(MaterialTheme.shapes.large)
                        .background(if (page.imageScale == ContentScale.Fit) BrandSoft else Color.Transparent),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(page.image),
                        contentDescription = null,
                        contentScale = page.imageScale,
                        modifier = if (page.imageScale == ContentScale.Fit) Modifier.fillMaxSize(0.5f) else Modifier.fillMaxSize()
                    )
                }
                Spacer(Modifier.height(32.dp))
                Text(page.title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(
                    page.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = InkMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        }

        PagerDots(
            count = pages.size,
            selected = pagerState.currentPage,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = Dimens.SectionGap)
        )

        if (isLast) {
            PrimaryButton("Create account", onClick = onCreateAccount)
            Spacer(Modifier.height(Dimens.ItemGap))
            SecondaryButton("I already have an account", onClick = onSignIn)
        } else {
            PrimaryButton(
                "Next",
                onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } }
            )
            Spacer(Modifier.height(Dimens.ItemGap))
            SecondaryButton("Sign in", onClick = onSignIn)
        }
        Spacer(Modifier.height(Dimens.FieldGap))
    }
}
