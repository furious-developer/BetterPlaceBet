package com.betterplacebet.di

import androidx.room.Room
import com.betterplacebet.data.local.BackupAndExportManager
import com.betterplacebet.data.local.BetterPlaceBetDatabase
import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.remote.AzuroService
import com.betterplacebet.data.remote.EspnLiveService
import com.betterplacebet.data.remote.OddsApiService
import com.betterplacebet.data.remote.PolymarketClobService
import com.betterplacebet.data.remote.PolymarketGammaService
import com.betterplacebet.data.remote.Web3RpcService
import com.betterplacebet.data.remote.Web3WalletConnector
import com.betterplacebet.data.remote.ai.AiProvider
import com.betterplacebet.data.remote.ai.AiProviderRouter
import com.betterplacebet.data.remote.ai.AnthropicAiProvider
import com.betterplacebet.data.remote.ai.GeminiAiProvider
import com.betterplacebet.data.remote.ai.OpenAiCompatibleProvider
import com.betterplacebet.data.repository.AiRepository
import com.betterplacebet.data.repository.BetRepository
import com.betterplacebet.data.repository.ScannerRepository
import com.betterplacebet.data.repository.WalletRepository
import com.betterplacebet.ui.screens.assistant.AiAssistantViewModel
import com.betterplacebet.ui.screens.scanner.ScannerViewModel
import com.betterplacebet.ui.screens.settings.WalletSettingsViewModel
import com.betterplacebet.ui.screens.tracker.BetTrackerViewModel
import com.betterplacebet.worker.BackgroundScannerScheduler
import com.betterplacebet.worker.PreKickoffClvWorker
import com.betterplacebet.worker.ValueScannerWorker
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.worker
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

val appModule = module {
    single {
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
            coerceInputValues = true
        }
    }

    single {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(65, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
    }

    single<OddsApiService> {
        val json: Json = get()
        Retrofit.Builder()
            .baseUrl("https://api.the-odds-api.com/v4/")
            .client(get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(OddsApiService::class.java)
    }

    single<PolymarketGammaService> {
        val json: Json = get()
        Retrofit.Builder()
            .baseUrl("https://gamma-api.polymarket.com/")
            .client(get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(PolymarketGammaService::class.java)
    }

    single<PolymarketClobService> {
        val json: Json = get()
        Retrofit.Builder()
            .baseUrl("https://clob.polymarket.com/")
            .client(get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(PolymarketClobService::class.java)
    }

    single { Web3RpcService(get(), get()) }
    single { EspnLiveService(get(), get()) }
    single { AzuroService(get(), get()) }

    // Local persistence (strictly non-destructive migrations)
    single {
        Room.databaseBuilder(
            androidContext(),
            BetterPlaceBetDatabase::class.java,
            "betterplacebet.db"
        )
            .addMigrations(BetterPlaceBetDatabase.MIGRATION_1_2)
            .build()
    }

    single { SecurePreferencesManager(androidContext()) }
    single { BackupAndExportManager(androidContext(), get(), get(), get()) }

    // Multi-provider AI engine
    single { GeminiAiProvider(get(), get()) }
    single { OpenAiCompatibleProvider(get(), get()) }
    single { AnthropicAiProvider(get(), get()) }
    single {
        val providers: List<AiProvider> = listOf(
            get<GeminiAiProvider>(),
            get<OpenAiCompatibleProvider>(),
            get<AnthropicAiProvider>()
        )
        AiProviderRouter(get(), providers)
    }

    // Repositories
    single { ScannerRepository(get(), get(), get(), get(), get(), get(), get(), get()) }
    single { BetRepository(get(), get(), get(), get()) }
    single { WalletRepository(get(), get()) }
    single { Web3WalletConnector(get(), get(), get()) }
    single { AiRepository(androidContext(), get(), get()) }

    // WorkManager
    single { BackgroundScannerScheduler(androidContext()) }
    worker { ValueScannerWorker(androidContext(), get(), get(), get()) }
    worker { PreKickoffClvWorker(androidContext(), get(), get(), get()) }

    // ViewModels
    viewModel { ScannerViewModel(get(), get(), get(), get(), get(), get()) }
    viewModel { AiAssistantViewModel(get(), get()) }
    viewModel { BetTrackerViewModel(get(), get(), get(), get(), get()) }
    viewModel { WalletSettingsViewModel(get(), get(), get(), get(), get(), get()) }
}
