package com.bido.basecamp.budget

import com.bido.basecamp.fromSnapshotV2
import com.fasterxml.jackson.databind.ObjectMapper
import java.nio.file.Files
import java.nio.file.Path

/** What reading the phone's last version 2 snapshot (snapshot.json + sync-status.json) produced. */
sealed class BudgetFetch {
    /** A readable version 2 snapshot; [receivedAt] is when the phone last actually synced (epoch millis). */
    data class Ok(val state: BudgetState, val receivedAt: Long) : BudgetFetch()
    /** No snapshot yet, or only an old version 1 one: the phone has not sent anything BaseCamp can show as current. */
    object Waiting : BudgetFetch()
    /** The files exist but could not be read or parsed. */
    data class Error(val message: String) : BudgetFetch()
}

object PhoneSnapshot {
    /** Modified time and size of both files, to skip a re-read while nothing changed. */
    fun signature(dir: Path): List<Long> = listOf("sync-status.json", "snapshot.json").flatMap {
        val f = dir.resolve(it)
        if (Files.exists(f)) listOf(Files.getLastModifiedTime(f).toMillis(), Files.size(f)) else listOf(-1L, -1L)
    }

    private const val BOM = '﻿'

    /** Reads the phone's stored snapshot. A missing file or a version 1 snapshot is [BudgetFetch.Waiting], never current data. */
    fun read(dir: Path): BudgetFetch {
        val snap = dir.resolve("snapshot.json")
        val status = dir.resolve("sync-status.json")
        if (!Files.exists(snap)) return BudgetFetch.Waiting
        return try {
            val mapper = ObjectMapper()
            val root = mapper.readTree(Files.readString(snap).trimStart(BOM))
            if (root == null || !root.isObject) return BudgetFetch.Error("snapshot.json is not a JSON object")
            if (root.path("version").asInt(1) < 2) return BudgetFetch.Waiting
            if (!Files.exists(status)) return BudgetFetch.Error("sync-status.json is missing")
            val st = mapper.readTree(Files.readString(status).trimStart(BOM))
            val at = st?.path("receivedAt")
            if (at == null || !at.canConvertToLong() || at.asLong() <= 0) return BudgetFetch.Error("sync-status.json has no receivedAt")
            BudgetFetch.Ok(BudgetState.fromSnapshotV2(root), at.asLong())
        } catch (e: Exception) {
            BudgetFetch.Error(e.message ?: e.javaClass.simpleName)
        }
    }
}
