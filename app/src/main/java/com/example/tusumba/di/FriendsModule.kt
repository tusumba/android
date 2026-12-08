package com.example.tusumba.di

import com.example.tusumba.data.friends.ApiFriendsRepository
import com.example.tusumba.data.friends.FriendsRepository
import com.example.tusumba.data.identity.api.DefaultApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.serialization.json.Json

@Module
@InstallIn(SingletonComponent::class)
object FriendsModule {
    @Provides
    @Singleton
    fun provideFriendsRepository(api: DefaultApi, json: Json): FriendsRepository = ApiFriendsRepository(api, json)
}
