// Copyright (c) 2026 Fancy (zyfzsi) <https://github.com/zyfzsi/NinebotDash>
// SPDX-License-Identifier: GPL-3.0-only
// Licensed under the GNU General Public License v3.0 with additional terms under Section 7 (see NOTICE).

package com.zyfzsi.ninebotdash.ble

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import com.zyfzsi.ninebotdash.core.ble.NinebotBLECredentialParser
import com.zyfzsi.ninebotdash.core.ble.NinebotBLECredentials
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

internal class NinebotRootImportException(message: String) : Exception(message)

internal object NinebotRootCredentialImporter {
    private const val MAX_PREFS_BYTES = 256 * 1024
    private const val MAX_DB_BYTES = 4 * 1024 * 1024
    private const val READ_TIMEOUT_SECONDS = 35L
    private const val DEVICE_PREFIX = "bluetooth_device_info_"
    private val macFormat = Regex("(?i)(?:[0-9a-f]{2}:){5}[0-9a-f]{2}")
    private val snFormat = Regex("[A-Z0-9]{14}")
    private val keyFormat = Regex("(?:[0-9a-f]{32}|[0-9a-f]{64})", RegexOption.IGNORE_CASE)

    private class Snapshot(val prefs: ByteArray, val database: ByteArray)
    private class Vehicle(val sn: String, val bleName: String, val mac: String)

    suspend fun read(context: Context, selection: String): NinebotBLECredentials = withContext(Dispatchers.IO) {
        try {
            // Android allocates a UID range of 100,000 per user or work profile.
            val snapshot = readSnapshot(android.os.Process.myUid() / 100_000)
            try {
                val vehicle = readVehicle(snapshot.prefs, selection.trim())
                val key = readPassword(context.cacheDir, snapshot.database, vehicle)
                NinebotBLECredentials(
                    sn = vehicle.sn,
                    bleKeyHex = key,
                    preferredDeviceAddress = vehicle.mac,
                    preferredDeviceName = vehicle.bleName
                )
            } finally {
                snapshot.prefs.fill(0)
                snapshot.database.fill(0)
            }
        } catch (_: IOException) {
            throw NinebotRootImportException("读取九号出行记录失败，请稍后重试")
        } catch (_: XmlPullParserException) {
            throw NinebotRootImportException("无法识别九号出行保存的车辆记录")
        } catch (_: SQLiteException) {
            throw NinebotRootImportException("无法打开九号出行的车辆数据库，可能是版本不兼容")
        }
    }

    private fun readVehicle(bytes: ByteArray, selection: String): Vehicle {
        val parser = Xml.newPullParser()
        parser.setInput(bytes.inputStream(), "UTF-8")
        val vehicles = mutableListOf<Vehicle>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.depth != 2 || parser.name != "string") continue
            val preference = parser.getAttributeValue(null, "name") ?: continue
            if (!preference.startsWith(DEVICE_PREFIX)) continue
            val data = try {
                JSONObject(parser.nextText())
            } catch (_: JSONException) {
                continue
            }
            val sn = (data.opt("sn") as? String)?.trim()?.uppercase(Locale.US).orEmpty()
            val mac = preference.removePrefix(DEVICE_PREFIX).uppercase(Locale.US)
            val id = data.opt("id") as? String
            val name = (data.opt("ble_name") as? String)?.trim().orEmpty()
            if (snFormat.matches(sn) && macFormat.matches(mac) && mac.equals(id, ignoreCase = true) && name.isNotEmpty()) {
                vehicles += Vehicle(sn, name, mac)
            }
        }
        if (vehicles.isEmpty()) throw NinebotRootImportException("九号出行尚未保存可识别的蓝牙车辆")
        val selected = vehicles.filter {
            selection.isEmpty() || selection.equals(it.sn, ignoreCase = true) || selection.equals(it.bleName, ignoreCase = true)
        }
        if (selected.isEmpty()) throw NinebotRootImportException("九号出行没有保存此车辆，请核对 SN 或蓝牙名")
        return selected.singleOrNull()
            ?: throw NinebotRootImportException(
                if (selection.isEmpty()) "找到多辆车，请先填写要读取的车辆 SN"
                else "找到多条匹配的车辆记录，请填写完整车辆 SN"
            )
    }

    private fun readPassword(cache: File, bytes: ByteArray, vehicle: Vehicle): String {
        val file = File.createTempFile("ninebot-root-", ".db", cache)
        val passwords = mutableSetOf<String>()
        try {
            file.writeBytes(bytes)
            val flags = SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            SQLiteDatabase.openDatabase(file.path, null, flags).use { database ->
                database.rawQuery(
                    "SELECT sn, name, password FROM DEVICE WHERE mac_address = ? COLLATE NOCASE",
                    arrayOf(vehicle.mac)
                ).use { rows ->
                    while (rows.moveToNext()) {
                        matchPassword(
                            vehicle.sn, vehicle.bleName, rows.getString(0), rows.getString(1), rows.getString(2)
                        )?.let(passwords::add)
                    }
                }
            }
        } finally {
            SQLiteDatabase.deleteDatabase(file)
        }
        if (passwords.size > 1) throw NinebotRootImportException("同一车辆存在多条不同的凭证，请在九号出行重新连接后重试")
        return passwords.singleOrNull()
            ?: throw NinebotRootImportException("九号出行未保存此车辆可直接导入的离线凭证")
    }

    // The caller has already matched the official app's exact MAC address.
    internal fun matchPassword(
        sn: String,
        bleName: String,
        databaseSn: String?,
        databaseName: String?,
        password: String?
    ): String? {
        val recordedSn = databaseSn.orEmpty().trim()
        if (recordedSn.isEmpty()) {
            if (databaseName != bleName) return null
        } else if (!sn.equals(recordedSn, ignoreCase = true)) {
            return null
        }
        val key = password.orEmpty().trim()
        if (!keyFormat.matches(key) || key.all { it == '0' }) return null
        return NinebotBLECredentialParser.normalizeHexKey(key)
    }

    private suspend fun readSnapshot(userId: Int): Snapshot = coroutineScope {
        val process = try {
            // A root shell can still inherit Android's isolated app data mounts.
            ProcessBuilder("su", "--mount-master", "-c", snapshotCommand(userId))
                .redirectError(File("/dev/null"))
                .start()
        } catch (_: IOException) {
            throw NinebotRootImportException("未找到 Root 命令，请检查手机的 Root 管理器")
        }
        try {
            val data = async(Dispatchers.IO) { process.inputStream.buffered().use(::decodeSnapshot) }
            if (!runInterruptible { process.waitFor(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS) }) {
                throw NinebotRootImportException("等待 Root 授权超时，请检查 Root 管理器后重试")
            }
            when (process.exitValue()) {
                0 -> data.await() ?: throw NinebotRootImportException("九号出行的本地记录不完整")
                42 -> throw NinebotRootImportException("本机九号出行尚无蓝牙记录，请先在九号出行连接车辆")
                43 -> throw NinebotRootImportException("九号出行正在更新蓝牙记录，请退出九号出行后重试")
                44 -> throw NinebotRootImportException("无法读取本机九号出行保存的蓝牙记录")
                45 -> throw NinebotRootImportException("Root 无法访问九号出行的数据目录，请确认九号出行和 NinebotDash 位于同一用户空间")
                else -> throw NinebotRootImportException("未获得 Root 权限，请在 Root 管理器中授权 NinebotDash")
            }
        } finally {
            process.destroyForcibly()
        }
    }

    private fun decodeSnapshot(input: InputStream): Snapshot? {
        val header = StringBuilder()
        while (header.length < 32) {
            val byte = input.read()
            if (byte == '\n'.code) break
            if (byte != ' '.code && byte !in '0'.code..'9'.code) return null
            header.append(byte.toChar())
        }
        val sizes = header.split(' ')
        if (sizes.size != 2) return null
        val prefs = sizes[0].toIntOrNull()?.takeIf { it in 1..MAX_PREFS_BYTES } ?: return null
        val db = sizes[1].toIntOrNull()?.takeIf { it in 1..MAX_DB_BYTES } ?: return null
        return try {
            val stream = DataInputStream(input)
            val prefsBytes = ByteArray(prefs).also(stream::readFully)
            val databaseBytes = ByteArray(db).also(stream::readFully)
            if (stream.read() == -1) Snapshot(prefsBytes, databaseBytes) else null
        } catch (_: EOFException) {
            null
        }
    }

    // Read just the official app's BLE device index and vehicle DB. Reject pending
    // SQLite writes or a replaced source instead of opening a potentially stale copy.
    private fun snapshotCommand(userId: Int): String = """
        [ "$(id -u)" = 0 ] || exit 41
        cd /data/user/$userId/cn.ninebot.ninebot || exit 45
        prefs=shared_prefs/bluetooth_device_info.xml
        db=databases/device-db
        [ -f "${'$'}prefs" ] && [ -f "${'$'}db" ] || exit 42
        [ -r "${'$'}prefs" ] && [ -r "${'$'}db" ] || exit 45
        for file in shared_prefs databases "${'$'}prefs" "${'$'}db" "${'$'}db-wal" "${'$'}db-journal"; do
            [ ! -L "${'$'}file" ] || exit 44
        done
        stamp() {
            for file in "${'$'}prefs" "${'$'}db" "${'$'}db-wal" "${'$'}db-journal"; do
                if [ -e "${'$'}file" ]; then
                    stat -c '%i:%s:%y:%z' "${'$'}file" || return 1
                else
                    printf 'missing\n'
                fi
            done
        }
        before=$(stamp) || exit 44
        [ ! -s "${'$'}db-wal" ] || exit 43
        if [ -s "${'$'}db-journal" ]; then
            magic=$(od -An -N 8 -tx1 "${'$'}db-journal" | tr -d ' \n')
            [ "${'$'}magic" = 0000000000000000 ] || exit 43
        fi
        prefs_size=$(stat -c '%s' "${'$'}prefs") || exit 44
        db_size=$(stat -c '%s' "${'$'}db") || exit 44
        [ "${'$'}prefs_size" -gt 0 ] && [ "${'$'}prefs_size" -le $MAX_PREFS_BYTES ] || exit 44
        [ "${'$'}db_size" -gt 0 ] && [ "${'$'}db_size" -le $MAX_DB_BYTES ] || exit 44
        printf '%s %s\n' "${'$'}prefs_size" "${'$'}db_size"
        head -c "${'$'}prefs_size" "${'$'}prefs" && head -c "${'$'}db_size" "${'$'}db" || exit 44
        after=$(stamp) || exit 44
        [ "${'$'}before" = "${'$'}after" ] || exit 43
    """.trimIndent()
}
