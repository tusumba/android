package com.example.tusumba.di

import com.example.tusumba.data.complaints.ApiComplaintsRepository
import com.example.tusumba.data.complaints.ComplaintsRepository
import com.example.tusumba.data.moderation.api.ComplaintsApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import retrofit2.Retrofit

@Module
@InstallIn(SingletonComponent::class)
object ComplaintsModule {
    @Provides
    @Singleton
    fun provideComplaintsRepository(retrofit: Retrofit, json: Json): ComplaintsRepository =
        ApiComplaintsRepository(retrofit.create(ComplaintsApi::class.java), json)
}
