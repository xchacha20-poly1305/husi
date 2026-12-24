package fr.husi.database

import androidx.room3.AutoMigration
import androidx.room3.ColumnTypeConverters
import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import fr.husi.fmt.BeanConverters

@Database(
    entities = [
        ProxyGroup::class,
        ProxyEntity::class,
        RuleEntity::class,
        AssetEntity::class,
        PluginEntity::class,
        RemoteServerEntity::class,
    ],
    version = 31,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3, spec = SagerDatabase_Migration_2_3::class),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6, spec = SagerDatabase_Migration_5_6::class),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11),
        AutoMigration(from = 11, to = 12),
        AutoMigration(from = 12, to = 13, spec = SagerDatabase_Migration_12_13::class),
        AutoMigration(from = 13, to = 14),
        AutoMigration(from = 14, to = 15, spec = SagerDatabase_Migration_14_15::class),
        AutoMigration(from = 15, to = 16),
        AutoMigration(from = 16, to = 17),
        AutoMigration(from = 17, to = 18),
        AutoMigration(from = 18, to = 19),
        AutoMigration(from = 19, to = 20),
        AutoMigration(from = 20, to = 21),
        AutoMigration(from = 21, to = 22),
        AutoMigration(from = 22, to = 23, spec = SagerDatabase_Migration_22_23::class),
        AutoMigration(from = 23, to = 24),
        AutoMigration(from = 24, to = 25),
        AutoMigration(from = 25, to = 26),
        AutoMigration(from = 26, to = 27),
        AutoMigration(from = 28, to = 29),
        AutoMigration(from = 29, to = 30),
        AutoMigration(from = 30, to = 31),
    ],
)
@ColumnTypeConverters(value = [BeanConverters::class])
@ConstructedBy(SagerDatabaseConstructor::class)
abstract class SagerDatabase : RoomDatabase() {

    companion object {

        val instance by lazy { SagerDatabaseProvider.create() }

        val groupDao get() = instance.groupDao()
        val proxyDao get() = instance.proxyDao()
        val rulesDao get() = instance.rulesDao()
        val assetDao get() = instance.assetDao()
        val pluginDao get() = instance.pluginDao()
        val remoteServerDao get() = instance.remoteServerDao()

    }

    abstract fun groupDao(): ProxyGroup.Dao
    abstract fun proxyDao(): ProxyEntity.Dao
    abstract fun rulesDao(): RuleEntity.Dao
    abstract fun assetDao(): AssetEntity.Dao
    abstract fun pluginDao(): PluginEntity.Dao
    abstract fun remoteServerDao(): RemoteServerEntity.Dao

}

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object SagerDatabaseConstructor : RoomDatabaseConstructor<SagerDatabase>
