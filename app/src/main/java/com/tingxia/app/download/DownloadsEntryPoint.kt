package com.tingxia.app.download

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DownloadsEntryPoint {
    fun downloads(): DownloadRepository
}
