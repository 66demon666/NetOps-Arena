package com.warfarellen.netops.arena.engine.provider

/** Turns saved games of older versions into what the game understands now. Nothing is charged for it. */
internal object Migration {
    /** From 1.0 beta, where blocks stood right in a point, to blocks inside devices. */
    fun toDevices(old: World): World {
        var id = old.nextId
        val types = old.blocks.associate { it.id to it.type }
        val (far, local) = old.wires.partition { it.link != Link.LOCAL }
        val sites = old.places.filter { it.kind == PlaceKind.CLIENT }.map { it.id }.toSet()

        // Points were big sheets, now they are cards of a map.
        var w = old.copy(places = emptyList(), devices = emptyList())
        old.places.forEach { w = w.copy(places = w.places + Provider.freeSpot(w, it.copy(x = it.x / 4, y = it.y / 4))) }

        val blocks = mutableListOf<Block>()
        val devices = mutableListOf<Device>()
        old.places.forEach { p ->
            val (panel, inner) = old.blocks.filter { it.place == p.id }.partition { it.type.isOnPanel }
            panel.filter { it.type == BlockType.SUBSCRIBERS }.forEach { b -> blocks += b.copy(device = null) }
            panel.filter { it.type == BlockType.UPLINK }.forEach { b -> blocks += b.copy(device = null, peer = if (p.id in sites) null else Peer.METRO) }
            parts(inner, local).forEach { part ->
                val name = old.devices.firstOrNull { d -> part.any { it.device == d.id } }?.name.orEmpty()
                val d = Device(id++, name, p.id, 1, if (p.id in sites) Chassis.LARGE else Chassis.entries.firstOrNull { it.slots >= part.size } ?: Chassis.LARGE)
                devices += d
                blocks += part.map { it.copy(device = d.id) }
            }
            if (inner.isEmpty() && p.id in sites) devices += Device(id++, "", p.id, 1, Chassis.LARGE)
        }

        // A cable between two jacks of one device has no sense any more, a cable between two points becomes a channel.
        val home = blocks.associate { it.id to it.device }
        val wires = local.filter { !(types[it.a.block] == BlockType.PORTS && types[it.b.block] == BlockType.PORTS && isOldJack(it.a.socket) && home[it.a.block] == home[it.b.block]) }.toMutableList()
        far.forEach { x ->
            val ends = listOf(x.a, x.b).map { jack ->
                val place = old.block(jack.block)?.place ?: return@forEach
                Block(id++, BlockType.TRUNK, place) to jack
            }
            ends.forEach { (trunk, jack) -> blocks += trunk; wires += Wire(id++, jack, End(trunk.id, "line")) }
            wires += x.copy(a = End(ends[0].first.id, "far"), b = End(ends[1].first.id, "far"))
        }

        return w.copy(
            blocks = blocks, devices = devices, wires = wires, nextId = id,
            events = old.events.mapNotNull { e ->
                if (e.kind != EventKind.ATTACK_DEVICE) e else blocks.firstOrNull { it.place == e.target && it.type == BlockType.ROUTES }?.device?.let { e.copy(target = it) }
            }
        )
    }

    /** Blocks that are joined by wires make one device, those without any go along with the first device. */
    private fun parts(blocks: List<Block>, wires: List<Wire>): List<List<Block>> {
        val group = blocks.associate { it.id to it.id }.toMutableMap()
        fun root(x: Int): Int { var r = x; while (group.getValue(r) != r) r = group.getValue(r); return r }
        fun unite(a: Int, b: Int) { if (a in group && b in group) group[root(a)] = root(b) }
        wires.forEach { if (!isOldJack(it.a.socket) && !isOldJack(it.b.socket)) unite(it.a.block, it.b.block) }
        blocks.filter { it.device != null }.groupBy { it.device }.values.forEach { d -> d.forEach { unite(it.id, d.first().id) } }
        val (joined, lone) = blocks.groupBy { root(it.id) }.values.partition { it.size > 1 }
        val rest = lone.flatten()
        return when {
            rest.isEmpty() -> joined
            joined.isEmpty() || joined.first().size + rest.size > Chassis.LARGE.slots -> joined + listOf(rest)
            else -> listOf(joined.first() + rest) + joined.drop(1)
        }
    }

    /** Boards had six jacks "j1" to "j6" that carried anything. */
    private fun isOldJack(socket: String) = socket.length == 2 && socket[0] == 'j'

    /** From the first 1.1 beta, where a whole house hung on one jack, to a port for every flat. Whoever was served keeps the service, and the schemes go to the grid. */
    fun toPorts(old: World): World {
        var w = old.copy(
            money = 1e12, research = Research.entries.toSet(), devices = emptyList(),
            orders = old.orders.map { o -> o.site?.let { o.copy(site = it.copy(slots = it.slots + Chassis.LARGE.units)) } ?: o },
            blueprints = old.blueprints.map { b ->
                fun jack(ref: String) = ref.substringBefore(':') + ":" + if (ref.last() < '4') "a${ref.last()}" else "u${ref.last() - '3'}"
                b.copy(blocks = b.blocks.map { it.copy(setup = it.setup.copy(vlans = it.setup.vlans.mapKeys { (k, _) -> jack(k) })) })
            },
            places = old.places.map { p -> p.copy(x = Provider.snap(p.x), y = Provider.snap(p.y), laid = cables(old, p)) }
        )
        w = w.copy(groups = w.groups.map { g ->
            val b = w.block(g.block)
            val p = b?.let { w.place(it.place) }
            if (b == null || p == null || p.kind == PlaceKind.CLIENT || b.peer != null) g else g.copy(count = minOf(g.count, Area.homes(p, b.segment).toDouble()))
        })

        // Who hung on which jack: cables of houses become bundles, all the others go to fast ports.
        val jacks = HashMap<String, String>()
        val people = mutableListOf<Triple<Int, Int, String>>()
        val fast = HashMap<Int, Int>()
        val wires = old.wires.mapNotNull { x ->
            val subscribers = listOf(x.a, x.b).firstOrNull { old.block(it.block)?.isNative == true }
            if (subscribers != null) { (if (subscribers === x.a) x.b else x.a).let { people += Triple(subscribers.block, it.block, it.socket) }; return@mapNotNull null }
            var ports = emptyList<Int>()
            fun end(e: End): End {
                if (old.block(e.block)?.type?.isBoard != true || !isOldJack(e.socket)) return e
                val n = fast.merge(e.block, 1, Int::plus)!!
                val name = if (n <= 4) "u$n" else "a${BlockType.PORTS.access + 5 - n}".also { ports = listOf(it.drop(1).toInt()) }
                jacks["${e.block}:${e.socket}"] = "${e.block}:$name"
                return End(e.block, name)
            }
            x.copy(a = end(x.a), b = end(x.b)).copy(ports = ports)
        }
        w = w.copy(wires = wires)

        // Every device gets a front as high as its boards need.
        fun lines(block: Int): Int { val b = w.block(block)!!; return Math.ceil((w.group(block)?.count ?: 0.0) / Lines.perPort(w, b, BlockType.PORTS)).toInt() }
        old.devices.forEach { d ->
            val mine = people.filter { w.block(it.second)?.device == d.id }
            val sum = mine.sumOf { lines(it.first) }
            val units = maxOf(w.boards(d.id).size, if (sum <= BlockType.PORTS.access) 1 else if (sum <= 2 * BlockType.PORTS48.access) 2 else 4)
            val size = Chassis.entries.first { it.units >= minOf(maxOf(units, d.size.units), 4) }
            val unit = w.devices.filter { it.place == d.place }.sumOf { it.size.units } + 1
            w = w.copy(devices = w.devices + d.copy(unit = unit, size = size))
        }
        people.forEach { (block, board, jack) ->
            val b = w.block(board) ?: return@forEach
            val isShared = w.place(b.place)!!.laid.values.any { it == Cable.SHARED } && w.block(block)!!.segment == Segment.FLATS
            if (!isShared && lines(block) > Provider.free(w, board).size && b.type == BlockType.PORTS) w = w.copy(blocks = w.blocks.map { if (it.id == board) it.copy(type = BlockType.PORTS48) else it })
            val done = mutableListOf<Int>()
            var at = if (isShared) 0 else board
            while (Provider.lack(w, block, if (at == 0) board else at) > 0 || done.isEmpty()) {
                if (at == 0) {
                    val t = Provider.build(w, if (isShared) BlockType.PON else BlockType.PORTS48, b.device!!)
                    if (t.problem != null) break
                    w = t.world
                    at = w.boards(b.device).last().id
                }
                val t = Provider.join(w, End(block, "line"), End(at, "a1"))
                if (t.problem != null) break
                w = t.world
                done += at
                at = 0
                if (done.size > 6 || isShared && Provider.lack(w, block, done.last()) == 0) break
            }
            val vlans = w.blocks.filter { it.device == b.device && "$board:$jack" in it.setup.vlans }
            val now = w.bundles(block).mapNotNull { x -> (if (x.a.socket == "line") x.b else x.a).takeIf { it.block in done } }
            vlans.forEach { v -> w = w.copy(blocks = w.blocks.map { if (it.id == v.id) it.copy(setup = it.setup.copy(vlans = it.setup.vlans + now.associate { e -> "${e.block}:${e.socket}" to v.setup.vlans.getValue("$board:$jack") })) else it }) }
            now.firstOrNull()?.let { jacks["$board:$jack"] = "${it.block}:${it.socket}" }
        }
        w = w.copy(blocks = w.blocks.map { b -> b.copy(setup = b.setup.copy(
            vlans = b.setup.vlans.entries.mapNotNull { (k, v) -> if (isOldJack(k.substringAfter(':'))) jacks[k]?.let { it to v } else k to v }.toMap(),
            routes = b.setup.routes.entries.mapNotNull { (k, ref) -> if (isOldJack(ref.substringAfter(':'))) jacks[ref]?.let { k to it } else k to ref }.toMap()
        )) })
        w.places.forEach { p -> w = Rack.settle(w, p.id) ?: w }
        return w.copy(money = old.money, research = old.research, edits = old.edits)
    }

    /** As many floors and streets as the subscribers of today need. Big houses get splitters, otherwise the riser and the rack would be too small. */
    private fun cables(w: World, p: Place): Map<Int, Cable> {
        val need = w.blocks.filter { it.place == p.id && it.isNative }.associate { it.segment to (w.group(it.id)?.count ?: 0.0) }
        val first = p.copy(laid = Area.first(p.kind))
        val kind = if (p.kind != PlaceKind.DATACENTER && (need[Segment.FLATS] ?: 0.0) > 96) Cable.SHARED else Cable.DIRECT
        // Lower floors first: the riser of an entrance takes them all.
        val zones = Area.zones(p).sortedWith(compareBy({ if (p.kind == PlaceKind.CABINET && kind == Cable.DIRECT && it.row * Area.FLATS >= Area.RISER) 1 else 0 }, { it.index }))
        return zones.fold(first.copy(laid = first.laid.mapValues { kind })) { now, z ->
            if (z.index in now.laid || need.all { (s, n) -> Area.homes(now, s) >= n } || kind == Cable.DIRECT && Area.metres(p, z) > Area.REACH) now else now.copy(laid = now.laid + (z.index to kind))
        }.laid
    }

    /** Numbers of the tasks of the stand before there were sixteen of them, by their old number. */
    private val LESSONS = listOf(0, 1, 2, 3, 5, 6, 8, 9, 10, 11, 14, 12, 13, 15)

    /** From blocks with wires drawn by hand to pipelines: one block of a kind for every step, the best one. The money for the others comes back. */
    fun toPipeline(old: World): World {
        var w = old.copy(lessons = old.lessons.mapNotNull { LESSONS.getOrNull(it) }.toSet())
        val exits = Net(old).exits
        old.devices.forEach { d ->
            val isSite = old.isSite(d.place)
            val (kept, extra) = sort(old.inside(d.id))
            val blocks = kept.map { b -> if (b.type != BlockType.BGP) b else {
                // Sessions used to come up by themselves.
                val own = exits.filter { old.block(it.block.id)?.place == d.place || it.device == d.id }.associate { it.block.id to (b.setup.sessions[it.block.id] ?: Session.of(it.block.peer)) }
                b.copy(setup = b.setup.copy(sessions = own))
            } }
            w = w.copy(money = w.money + if (isSite) 0.0 else extra.sumOf(::priceOf), blocks = w.blocks - old.inside(d.id).toSet() + blocks)
            Pipeline.builtIn.filter { t -> blocks.none { it.type == t } }.forEach { t -> w = w.copy(blocks = w.blocks + Block(w.nextId, t, d.place, device = d.id), nextId = w.nextId + 1) }
            w = Pipeline.wire(w, d.id)
        }
        val ids = w.blocks.map { it.id }.toSet()
        return w.copy(
            wires = w.wires.filter { it.a.block in ids && it.b.block in ids }, troubles = w.troubles.filter { it.block in ids },
            blueprints = old.blueprints.map { b ->
                val kept = sort(b.blocks).first
                val last = b.blocks.maxOfOrNull { it.id } ?: 0
                b.copy(blocks = kept + Pipeline.builtIn.filter { t -> kept.none { it.type == t } }.mapIndexed { i, t -> Block(last + 1 + i, t, 0) })
            }
        )
    }

    private fun priceOf(b: Block): Double = (0 until b.level).sumOf { b.type.priceAt(it) }

    /** What stays in a pipeline and what is paid back. */
    private fun sort(blocks: List<Block>): Pair<List<Block>, List<Block>> {
        val (boards, others) = blocks.partition { it.type.isBoard }
        val best = others.filter { !it.type.isRetired }.groupBy { it.type }.map { (_, l) -> l.maxBy { it.level } }
        val types = best.map { it.type }.toSet()
        fun isUseful(t: BlockType): Boolean = Pipeline.needs(t)?.let { it in types && isUseful(it) } ?: true
        val kept = boards + best.filter { isUseful(it.type) }.map { b -> when (b.type) {
            BlockType.SCHEDULER -> b.copy(setup = b.setup.copy(shape = 0))
            BlockType.COPP -> b.copy(setup = Setup(guard = mapOf(Control.OTHER to b.setup.limit)))
            else -> b
        } }
        return kept to blocks.filter { b -> kept.none { it.id == b.id } }
    }
}
