package com.example.tusumba.di

import com.example.tusumba.data.events.EventTeamRepository
import com.example.tusumba.data.events.AvailableUserNames
import com.example.tusumba.data.events.api.TeamApi
import com.example.tusumba.data.identity.api.DefaultApi as IdentityApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import retrofit2.Retrofit

@Module
@InstallIn(SingletonComponent::class)
internal object EventTeamModule {
    @Provides
    fun provideEventTeamRepository(retrofit: Retrofit, identityApi: IdentityApi, json: Json, names: AvailableUserNames) =
        EventTeamRepository(retrofit.create(TeamApi::class.java), identityApi, json, names)
}
