@file:Suppress("ClassName")

package fr.husi.database

import androidx.room3.DeleteColumn
import androidx.room3.migration.AutoMigrationSpec
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import fr.husi.fmt.singbox.SingBoxConstants
@DeleteColumn.Entries(
    DeleteColumn(
        tableName = "proxy_entities",
        columnName = "nekoBean",
    ),
)
class SagerDatabase_Migration_2_3 : AutoMigrationSpec

object SagerDatabase_Migration_3_4 : Migration(3, 4) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("""ALTER TABLE `rules` ADD `clientType` TEXT NOT NULL DEFAULT ''""")
    }
}

object SagerDatabase_Migration_4_5 : Migration(4, 5) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("""ALTER TABLE `rules` ADD `clashMode` TEXT NOT NULL DEFAULT ''""")
    }
}

@DeleteColumn.Entries(
    DeleteColumn(
        tableName = "proxy_entities",
        columnName = "trojanGoBean",
    ),
    DeleteColumn(
        tableName = "rules",
        columnName = "ruleSet",
    ),
)
class SagerDatabase_Migration_5_6 : AutoMigrationSpec

object SagerDatabase_Migration_6_7 : Migration(6, 7) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("DELETE FROM proxy_entities WHERE type = " + ProxyEntity.TYPE_TROJAN_GO.toString())
        connection.execSQL("DELETE FROM proxy_entities WHERE type = " + ProxyEntity.TYPE_NEKO.toString())
    }
}

@DeleteColumn.Entries(
    DeleteColumn(
        tableName = "proxy_groups",
        columnName = "isSelector",
    ),
)
class SagerDatabase_Migration_12_13 : AutoMigrationSpec

@DeleteColumn.Entries(
    DeleteColumn(
        tableName = "proxy_entities",
        columnName = "uuid",
    ),
)
class SagerDatabase_Migration_14_15 : AutoMigrationSpec

@DeleteColumn.Entries(
    DeleteColumn(
        tableName = "proxy_groups",
        columnName = "frontProxy",
    ),
    DeleteColumn(
        tableName = "proxy_groups",
        columnName = "landingProxy",
    ),
)
class SagerDatabase_Migration_22_23 : AutoMigrationSpec

object SagerDatabase_Migration_27_28 : Migration(27, 28) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `_new_rules` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `userOrder` INTEGER NOT NULL,
                `enabled` INTEGER NOT NULL,
                `invert` INTEGER NOT NULL DEFAULT 0,
                `domains` TEXT NOT NULL,
                `ip` TEXT NOT NULL,
                `port` TEXT NOT NULL,
                `sourcePort` TEXT NOT NULL,
                `network` TEXT NOT NULL,
                `source` TEXT NOT NULL,
                `protocol` TEXT NOT NULL,
                `clientType` TEXT NOT NULL DEFAULT '',
                `packages` TEXT NOT NULL,
                `packageNameRegex` TEXT NOT NULL DEFAULT '',
                `ssid` TEXT NOT NULL,
                `bssid` TEXT NOT NULL,
                `clashMode` TEXT NOT NULL DEFAULT '',
                `networkType` TEXT NOT NULL DEFAULT '',
                `networkIsExpensive` INTEGER NOT NULL DEFAULT 0,
                `networkInterfaceAddress` TEXT NOT NULL DEFAULT '',
                `action` TEXT NOT NULL DEFAULT '',
                `dnsOnly` INTEGER NOT NULL DEFAULT 0,
                `outbound` INTEGER NOT NULL,
                `overrideAddress` TEXT NOT NULL DEFAULT '',
                `overridePort` INTEGER NOT NULL DEFAULT 0,
                `tlsFragment` TEXT NOT NULL DEFAULT '',
                `tlsFragmentFallbackDelay` TEXT NOT NULL DEFAULT '',
                `tlsSpoof` TEXT NOT NULL DEFAULT '',
                `tlsSpoofMethod` TEXT NOT NULL DEFAULT '',
                `resolveStrategy` TEXT NOT NULL DEFAULT '',
                `resolveDisableCache` INTEGER NOT NULL DEFAULT 0,
                `resolveRewriteTTL` INTEGER NOT NULL DEFAULT -1,
                `resolveClientSubnet` TEXT NOT NULL DEFAULT '',
                `sniffTimeout` TEXT NOT NULL DEFAULT '',
                `sniffers` TEXT NOT NULL DEFAULT '',
                `customConfig` TEXT NOT NULL DEFAULT '',
                `customDnsConfig` TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        connection.execSQL(
            """
            INSERT INTO `_new_rules` (
                `id`, `name`, `userOrder`, `enabled`, `invert`,
                `domains`, `ip`, `port`, `sourcePort`, `network`, `source`, `protocol`,
                `clientType`, `packages`, `packageNameRegex`, `ssid`, `bssid`, `clashMode`,
                `networkType`, `networkIsExpensive`, `networkInterfaceAddress`,
                `action`, `dnsOnly`, `outbound`,
                `overrideAddress`, `overridePort`,
                `tlsFragment`, `tlsFragmentFallbackDelay`, `tlsSpoof`, `tlsSpoofMethod`,
                `resolveStrategy`, `resolveDisableCache`, `resolveRewriteTTL`, `resolveClientSubnet`,
                `sniffTimeout`, `sniffers`, `customConfig`, `customDnsConfig`
            )
            SELECT
                `id`, `name`, `userOrder`, `enabled`, `invert`,
                `domains`, `ip`, `port`, `sourcePort`, `network`, `source`, `protocol`,
                `clientType`, `packages`, `packageNameRegex`, `ssid`, `bssid`, `clashMode`,
                `networkType`, `networkIsExpensive`, `networkInterfaceAddress`,
                `action`, `dnsOnly`, `outbound`,
                `overrideAddress`, `overridePort`,
                CASE
                    WHEN `tlsFragment` != 0 THEN '${SingBoxConstants.TLS_FRAGMENT_SEGMENT}'
                    WHEN `tlsRecordFragment` != 0 THEN '${SingBoxConstants.TLS_FRAGMENT_RECORD}'
                    ELSE ''
                END,
                `tlsFragmentFallbackDelay`, `tlsSpoof`, `tlsSpoofMethod`,
                `resolveStrategy`, `resolveDisableCache`, `resolveRewriteTTL`, `resolveClientSubnet`,
                `sniffTimeout`, `sniffers`, `customConfig`, `customDnsConfig`
            FROM `rules`
            """.trimIndent(),
        )
        connection.execSQL("DROP TABLE `rules`")
        connection.execSQL("ALTER TABLE `_new_rules` RENAME TO `rules`")
        connection.execSQL("ALTER TABLE `proxy_entities` ADD COLUMN `sstpBean` BLOB DEFAULT NULL")
    }
}
