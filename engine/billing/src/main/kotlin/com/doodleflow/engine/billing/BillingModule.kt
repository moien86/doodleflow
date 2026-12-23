package com.doodleflow.engine.billing

import com.doodleflow.core.domain.engine.PremiumStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class BillingModule {
    @Binds
    abstract fun bindPremiumStore(impl: MyketStore): PremiumStore
}
