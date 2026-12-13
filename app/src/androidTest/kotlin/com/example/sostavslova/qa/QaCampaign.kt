package com.example.sostavslova.qa

import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.core.WordIndex
import com.example.sostavslova.data.CampaignCatalog
import com.example.sostavslova.data.CampaignProgressSlot.NORMAL
import com.example.sostavslova.data.CampaignContext
import com.example.sostavslova.data.CampaignSelectionCoordinator
import com.example.sostavslova.data.RiddlesRepository
import com.example.sostavslova.data.WordRepository
import com.example.sostavslova.di.AppContainer
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job

/** Только синтетические данные; пользовательский progress не используется. */
internal object QaCampaign {
    val words = listOf("кот", "крот", "торт", "карта", "река", "трек", "рак", "рот")
    val json = """
        {"version":2,"countMinLength":4,
         "stages":[{"number":1,"firstLevel":1,"lastLevel":1},
                   {"number":2,"firstLevel":2,"lastLevel":2},
                   {"number":3,"firstLevel":3,"lastLevel":3}],
         "levels":[
          {"number":1,"word":"картотека","stage":1,"requiredStars":1,"tasks":[
           {"id":"count1","type":"T1","n":2},
           {"id":"initial1","type":"T2","letter":"к","n":1},
           {"id":"riddle1","type":"T4","targets":["кот"]}]},
          {"number":2,"word":"электротрактор","stage":2,"requiredStars":1,"tasks":[
           {"id":"long2","type":"T3","minLength":4,"hintTarget":"трек"},
           {"id":"ending2","type":"T5","ending":"от","minLength":3}]},
          {"number":3,"word":"электрокарта","stage":3,"requiredStars":2,"tasks":[
           {"id":"theme3","type":"T6","category":"animals","n":2,"words":["кот","крот","рак"]},
           {"id":"contains3","type":"T7","letter":"р","n":1},
           {"id":"count3","type":"T1","n":3}]}]}
    """.trimIndent()

    fun container(
        file: File,
        words: WordRepository? = null,
        campaignJson: String = json,
        riddles: RiddlesRepository = RiddlesRepository { "Синтетическое существо для проверки игрового сценария." },
    ): AppContainer =
        AppContainer(object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun getApplicationContext(): Context = this
            // Новый progress получает новое время; restart того же progress сохраняет оба файла.
            override fun getFilesDir(): File = File(requireNotNull(file.parentFile), "${file.name}.files")
        },
            readCampaign = { campaignJson },
            words = words ?: WordRepository({ this.words.joinToString("\n") }),
            riddles = riddles,
            progressFile = { file },
        ).also { it.random = Random(42) }

    fun selection(container: AppContainer) = CampaignSelectionCoordinator(
        container.applicationScope,
        loadCatalog = {
            val normal = container.campaignRegistry.catalog().requireDescriptor(NORMAL.campaignKey)
            CampaignCatalog(normal.key, mapOf(normal.key to normal))
        },
        loadContext = { key ->
            val campaign = requireNotNull(container.levelsRepository.getCampaign())
            val descriptor = container.campaignRegistry.catalog().requireDescriptor(key)
                .copy(levelCount = campaign.levels.size, maxStars = campaign.maxStars)
            CampaignContext(descriptor, campaign, container.riddlesRepository, container.wordRepository)
        },
        progress = container.progressRepository,
    )
}

internal suspend fun AppContainer.closeQa() {
    try {
        if (applicationScope.coroutineContext.job.isActive) awaitSaved()
    } finally {
        applicationScope.cancel()
        applicationScope.coroutineContext.job.join()
    }
}

/** Ловит перебор на Main детерминированно, независимо от скорости устройства. */
internal class DictionaryProbe(private val values: List<String>) : AbstractList<String>() {
    val reads = AtomicInteger()
    val mainReads = AtomicInteger()
    val lastReadIndex = AtomicInteger(-1)
    private fun accessed() {
        reads.incrementAndGet()
        if (Looper.myLooper() == Looper.getMainLooper()) mainReads.incrementAndGet()
    }
    override val size: Int get() { accessed(); return values.size }
    override fun get(index: Int): String {
        accessed()
        lastReadIndex.updateAndGet { maxOf(it, index) }
        return values[index]
    }
    fun index(): WordIndex = WordIndex(this)
}
