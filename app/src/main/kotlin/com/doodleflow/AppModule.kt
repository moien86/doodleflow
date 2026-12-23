package com.doodleflow

import com.doodleflow.core.domain.access.ServerConfig
import com.doodleflow.core.domain.pricing.TokenPolicy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    fun tokenPolicy() = TokenPolicy(isUnlimited = BuildConfig.UNLIMITED_TOKENS)

    @Provides
    fun serverConfig() = ServerConfig(BuildConfig.SERVER_URL, BuildConfig.VERSION_NAME)
}
