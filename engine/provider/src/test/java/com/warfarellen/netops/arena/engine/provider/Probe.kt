package com.warfarellen.netops.arena.engine.provider
fun dump(w: World, r: Report): String = buildString {
    w.blocks.forEach { b -> appendLine("${b.id} ${b.type} L${b.level} load=${"%.0f".format(r.load[b.id] ?: 0.0)}/${"%.0f".format(b.speed)} loss=${"%.2f".format(r.loss[b.id] ?: 0.0)} ${r.notes[b.id]?.mapValues { "%.1f".format(it.value) }}") }
    r.flows.forEach { f -> appendLine("${f.flow.traffic} ${f.flow.from}->${f.flow.to} ${"%.1f/%.1f".format(f.flow.up, f.flow.down)} share=${"%.3f".format(f.share)} delay=${"%.0f".format(f.delay)} ${f.losses.take(3).map { "${it.reason}@${it.block}=${"%.2f".format(it.share)}" }}") }
}
