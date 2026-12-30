package com.fitness.app.ui.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut

private const val DURATION = 280
private val enterEase = FastOutSlowInEasing

// 子页切换：仅「水平位移 + 淡入淡出」，不做缩放（缩放会触发整页重绘缩放，且与位移叠加显得花哨）。
fun AnimatedContentTransitionScope<*>.slideInHorizontally() =
    slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(DURATION, easing = enterEase)) { it / 4 } +
        fadeIn(tween(DURATION, easing = enterEase))

fun AnimatedContentTransitionScope<*>.slideOutHorizontally() =
    slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(DURATION, easing = enterEase)) { it / 6 } +
        fadeOut(tween(DURATION / 2))

fun AnimatedContentTransitionScope<*>.popSlideInHorizontally() =
    slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(DURATION, easing = enterEase)) { it / 6 } +
        fadeIn(tween(DURATION, easing = enterEase))

fun AnimatedContentTransitionScope<*>.popSlideOutHorizontally() =
    slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(DURATION, easing = enterEase)) { it / 4 } +
        fadeOut(tween(DURATION / 2))

// Tab 间：淡出先于淡入（fade-through），两页不同时半透明叠加，底栏零抖动。
fun tabFadeIn() = fadeIn(tween(180, delayMillis = 70, easing = LinearOutSlowInEasing))
fun tabFadeOut() = fadeOut(tween(70))
