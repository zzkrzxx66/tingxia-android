package com.tingxia.app.di

import android.content.Context
import androidx.room.Room
import com.tingxia.app.data.db.BookmarkDao
import com.tingxia.app.data.db.BookDao
import com.tingxia.app.data.db.ChapterDao
import com.tingxia.app.data.db.TingXiaDatabase
import com.tingxia.app.data.db.migration.MIGRATION_1_2
import com.tingxia.app.data.db.migration.MIGRATION_2_3
import com.tingxia.app.data.db.migration.MIGRATION_3_4
import com.tingxia.app.data.db.migration.MIGRATION_4_5
import com.tingxia.app.data.db.migration.MIGRATION_5_6
import com.tingxia.app.data.db.migration.MIGRATION_6_7
import com.tingxia.app.data.db.migration.MIGRATION_7_8
import com.tingxia.app.data.db.migration.MIGRATION_8_9
import com.tingxia.app.data.db.migration.MIGRATION_9_10
import com.tingxia.app.data.db.migration.MIGRATION_10_11
import com.tingxia.app.data.db.migration.MIGRATION_11_12
import com.tingxia.app.data.db.migration.MIGRATION_18_19
import com.tingxia.app.data.db.ListenSessionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import com.tingxia.app.music.data.MIGRATION_12_13
import com.tingxia.app.music.data.MIGRATION_13_14

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): TingXiaDatabase =
        Room.databaseBuilder(context, TingXiaDatabase::class.java, "tingxia.db")
            .addMigrations(
                MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
                MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, com.tingxia.app.download.MIGRATION_14_15,
                com.tingxia.app.music.data.MIGRATION_15_16, com.tingxia.app.music.data.MIGRATION_16_17,
                com.tingxia.app.music.data.MIGRATION_17_18,
                MIGRATION_18_19,
            )
            .build()

    @Provides
    fun provideDownloadDao(db: TingXiaDatabase): com.tingxia.app.download.DownloadDao = db.downloadDao()

    @Provides
    fun provideMusicDao(db: TingXiaDatabase): com.tingxia.app.music.data.MusicDao = db.musicDao()

    @Provides
    fun provideBookDao(db: TingXiaDatabase): BookDao = db.bookDao()

    @Provides
    fun provideChapterDao(db: TingXiaDatabase): ChapterDao = db.chapterDao()

    @Provides
    fun provideBookmarkDao(db: TingXiaDatabase): BookmarkDao = db.bookmarkDao()

    @Provides
    fun provideListenSessionDao(db: TingXiaDatabase): ListenSessionDao = db.listenSessionDao()
}
