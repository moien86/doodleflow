package com.doodleflow.feature.editor

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.designsystem.component.label
import com.doodleflow.core.domain.access.Premium
import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.domain.repository.PremiumRepository
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.domain.repository.TemplateRepository
import com.doodleflow.core.domain.usecase.DrawingSource
import com.doodleflow.core.domain.usecase.GenerateDrawingUseCase
import com.doodleflow.core.domain.usecase.GenerationStage
import com.doodleflow.core.domain.usecase.GenerationState
import com.doodleflow.core.domain.usecase.RenderDrawingUseCase
import com.doodleflow.core.domain.usecase.availableComplexities
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingQuality
import com.doodleflow.core.model.DrawingSpeed
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.core.model.ProcessingConfiguration
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditorUiState(
    /** Null while loading, or when the template no longer exists ([error] is set then). */
    val source: DrawingSource? = null,
    val style: DrawingStyle = DrawingStyle.SKETCH,
    val complexity: DrawingComplexity = DrawingComplexity.MEDIUM,
    val quality: DrawingQuality = DrawingQuality.MAX,
    val invert: Boolean = false,
    val speed: DrawingSpeed = DrawingSpeed.NATURAL,
    val preview: ProcessedDrawing? = null,
    val isRendering: Boolean = true,
    val error: String? = null,
    val styleThumbnails: Map<DrawingStyle, ProcessedDrawing> = emptyMap(),
    val premium: Premium = Premium(),
    /** Non-null from tapping Generate until the result was handled. */
    val generation: GenerationState? = null,
) {
    /** What Generate goes through with these choices, in order. */
    val stages: List<GenerationStage> get() = GenerationStage.entries.filter {
        when (it) {
            GenerationStage.READING_PHOTO, GenerationStage.FINDING_CONTOURS -> source is DrawingSource.Image
            GenerationStage.SHADING -> source is DrawingSource.Image && style != DrawingStyle.LINE_ART
            else -> true
        }
    }
    val complexities: List<DrawingComplexity> get() = source?.availableComplexities().orEmpty()
    val cost: Int get() = TokenPricing.costFor(complexity)
    /** Can be tried out in the preview, but not generated. */
    val isLocked: Boolean get() = source?.let { !premium.opens(it, quality) } ?: false
    val canGenerate: Boolean get() = preview != null && error == null && generation == null
}

@HiltViewModel
class EditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val templates: TemplateRepository,
    private val render: RenderDrawingUseCase,
    private val generateDrawing: GenerateDrawingUseCase,
    private val settings: SettingsRepository,
    private val premium: PremiumRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    private var generationJob: Job? = null

    init {
        viewModelScope.launch {
            settings.settings.collect { preferences -> _state.update { it.copy(speed = preferences.drawingSpeed) } }
        }
        viewModelScope.launch {
            premium.premium.collect { access -> _state.update { it.copy(premium = access) } }
        }
        viewModelScope.launch {
            val source = loadSource(savedState)
            if (source == null) {
                _state.update { it.copy(isRendering = false, error = "This template is no longer available.") }
                return@launch
            }
            _state.update {
                // Open a template the way it was drawn, a photo at a level that suits most pictures.
                val complexity = if (source is DrawingSource.Template) source.template.complexity else it.complexity
                it.copy(source = source, complexity = complexity)
            }
            launch { renderPreviews() }
            launch { renderStyleThumbnails(source) }
        }
    }

    private suspend fun loadSource(savedState: SavedStateHandle): DrawingSource? {
        val imageUri = savedState.get<String>(DoodleFlowRoutes.ARG_IMAGE_URI)
        if (imageUri != null) return DrawingSource.Image(imageUri)
        val templateId = savedState.get<String>(DoodleFlowRoutes.ARG_TEMPLATE_ID) ?: return null
        return templates.getTemplate(templateId)?.let(DrawingSource::Template)
    }

    private suspend fun renderPreviews() {
        _state.map { state -> state.source?.let { it to state.configuration().copy(workingSizePx = state.quality.previewSizePx) } }
            .filterNotNull()
            .distinctUntilChanged()
            .collectLatest { (source, configuration) ->
                _state.update { it.copy(isRendering = true, error = null) }
                try {
                    val drawing = render(source, configuration)
                    _state.update { it.copy(preview = drawing, isRendering = false) }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    _state.update { it.copy(preview = null, isRendering = false, error = describe(error)) }
                }
            }
    }

    private suspend fun renderStyleThumbnails(source: DrawingSource) {
        for (style in DrawingStyle.entries) {
            val drawing = try {
                render(source, ProcessingConfiguration(style, DrawingComplexity.SIMPLE, workingSizePx = THUMBNAIL_SIZE_PX))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                continue // The preview reports the problem; the tile just stays blank.
            }
            _state.update { it.copy(styleThumbnails = it.styleThumbnails + (style to drawing)) }
        }
    }

    fun selectStyle(style: DrawingStyle) = _state.update { it.copy(style = style) }

    fun selectComplexity(complexity: DrawingComplexity) = _state.update { it.copy(complexity = complexity) }

    fun selectQuality(quality: DrawingQuality) = _state.update { it.copy(quality = quality) }

    fun setInvert(invert: Boolean) = _state.update { it.copy(invert = invert) }

    fun selectSpeed(speed: DrawingSpeed) = settings.update { it.copy(drawingSpeed = speed) }

    fun generate() {
        val current = _state.value
        val source = current.source ?: return
        if (!current.canGenerate || generationJob?.isActive == true) return
        val name = when (source) {
            is DrawingSource.Template -> source.template.name
            is DrawingSource.Image -> "My ${current.style.label}"
        }
        generationJob = viewModelScope.launch {
            try {
                generateDrawing(source, current.configuration(), name)
                    .collect { generation -> _state.update { it.copy(generation = generation) } }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(generation = GenerationState.Failed(describe(error))) }
            }
        }
    }

    /** Cancels a running generation, or closes its result. Held tokens go back by themselves. */
    fun dismissGeneration() {
        generationJob?.cancel()
        _state.update { it.copy(generation = null) }
    }

    private fun describe(error: Exception): String {
        if (error is DoodleFlowException) return error.message
        Log.e("DoodleFlow", "Unexpected editor failure", error)
        return "Something went wrong. Please try again."
    }

    private fun EditorUiState.configuration() = ProcessingConfiguration(style, complexity, invert, quality)

    /** Fine flow lines only show their character when they have some pixels to live in. */
    private val DrawingQuality.previewSizePx: Int
        get() = if (this == DrawingQuality.ULTRA_MAX) 720 else ProcessingConfiguration.PREVIEW_SIZE_PX

    private companion object {
        const val THUMBNAIL_SIZE_PX = 160
    }
}
