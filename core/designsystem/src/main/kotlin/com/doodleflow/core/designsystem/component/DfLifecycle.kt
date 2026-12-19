package com.doodleflow.core.designsystem.component

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

// The frozen catalog lacks lifecycle-runtime-compose; use the platform's lifecycle gate, not a custom one.
@Composable
fun <T> StateFlow<T>.collectWhileStarted(): State<T> {
    val owner = LocalLifecycleOwner.current
    return produceState(value, this, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            this@collectWhileStarted.collect { value = it }
        }
    }
}

@Composable
fun <T> DfCollectEffects(effects: Flow<T>, onEffect: suspend (T) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val handler by rememberUpdatedState(onEffect)
    LaunchedEffect(effects, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            effects.collect { handler(it) }
        }
    }
}

@Composable
fun DfOnResume(onResume: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val handler by rememberUpdatedState(onResume)
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) handler()
        }
        owner.lifecycle.addObserver(observer)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) handler()
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}
