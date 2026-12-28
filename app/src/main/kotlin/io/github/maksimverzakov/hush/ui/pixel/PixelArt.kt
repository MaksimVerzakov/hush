package io.github.maksimverzakov.hush.ui.pixel

import io.github.maksimverzakov.hush.model.SoundType

/** Immutable 1-bit picture. [xs] and [ys] hold the lit cells. */
class Sprite(val width: Int, val height: Int, val xs: IntArray, val ys: IntArray) {
    val size: Int get() = xs.size

    /** The unlit cells that closed outlines hold, as `y * width + x`. Lines that touch at corners count as closed. */
    val inside: IntArray by lazy {
        val closed = BooleanArray(width * height)
        for (i in 0 until size) closed[ys[i] * width + xs[i]] = true
        // Whatever can be reached from the edge without crossing a line is outside.
        val open = ArrayDeque<Int>()
        fun visit(x: Int, y: Int) {
            if (x !in 0 until width || y !in 0 until height || closed[y * width + x]) return
            closed[y * width + x] = true
            open.add(y * width + x)
        }
        for (x in 0 until width) { visit(x, 0); visit(x, height - 1) }
        for (y in 0 until height) { visit(0, y); visit(width - 1, y) }
        while (open.isNotEmpty()) {
            val cell = open.removeFirst()
            val x = cell % width
            val y = cell / width
            visit(x - 1, y); visit(x + 1, y); visit(x, y - 1); visit(x, y + 1)
        }
        closed.indices.filterNot { closed[it] }.toIntArray()
    }

    /** The same picture moved so that its middle column is [x]. */
    fun centeredAt(x: Int): Sprite {
        val shift = x - width / 2
        return Sprite(width + shift, height, IntArray(size) { xs[it] + shift }, ys)
    }

    /** The same picture with every cell drawn as a square of [scale] x [scale] cells. */
    fun enlarged(scale: Int): Sprite {
        if (scale == 1) return this
        val copies = scale * scale
        return Sprite(
            width = width * scale,
            height = height * scale,
            xs = IntArray(size * copies) { xs[it / copies] * scale + it % copies % scale },
            ys = IntArray(size * copies) { ys[it / copies] * scale + it % copies / scale },
        )
    }

    companion object {
        fun parse(art: String): Sprite {
            val rows = art.trimIndent().lines()
            val lit = rows.flatMapIndexed { y, row ->
                row.mapIndexedNotNull { x, c -> if (c == '#') x to y else null }
            }
            return Sprite(
                width = rows.maxOf { it.length },
                height = rows.size,
                xs = IntArray(lit.size) { lit[it].first },
                ys = IntArray(lit.size) { lit[it].second },
            )
        }
    }
}

/** Every hand-drawn picture in the app. Icons are 24x24 with two-pixel lines. */
object PixelArt {
    private const val ARROW_STEPS = 3
    private const val BACKGROUND_STEPS = 4

    fun icon(sound: SoundType): Sprite = when (sound) {
        SoundType.WHITE_NOISE -> white
        SoundType.PINK_NOISE -> pink
        SoundType.BROWN_NOISE -> brown
        SoundType.WOMB -> womb
        SoundType.RAIN -> rain
        SoundType.FAN -> fan
        SoundType.CAR -> car
        SoundType.PLANE -> plane
    }

    private val white = Sprite.parse(
        """
        ........................
        ......##...##...##......
        ......##...##...##......
        ........................
        ........................
        ......##...##...##......
        .##..####.####.####..##.
        .##..####.####.####..##.
        ......##...##...##......
        ........................
        ......##...##...##......
        .##..####.####.####..##.
        .##..####.####.####..##.
        ......##...##...##......
        ........................
        ......##...##...##......
        .##..####.####.####..##.
        .##..####.####.####..##.
        ......##...##...##......
        ........................
        ........................
        ......##...##...##......
        ......##...##...##......
        ........................
        """,
    )

    private val pink = Sprite.parse(
        """
        ........................
        ........................
        ........................
        ........................
        ........................
        ........................
        ..###.....###.....###...
        .#####...#####...#####..
        .#####...#####...#####..
        .##.##...##.##...##.##..
        .##.##...##.##...##.##..
        .##.###.###.###.###.###.
        .##.###.###.###.###.###.
        .....##.##...##.##......
        .....##.##...##.##......
        .....#####...#####......
        .....#####...#####......
        ......###.....###.......
        ........................
        ........................
        ........................
        ........................
        ........................
        ........................
        """,
    )

    private val brown = Sprite.parse(
        """
        ........................
        ........................
        ........................
        ........................
        ..#####.........#####...
        .#######.......#######..
        .###.####.....####.###..
        .##...####...####...###.
        .##....####.####.....##.
        ........#######.........
        .........#####..........
        ........................
        ........................
        ..#####.........#####...
        .#######.......#######..
        .###.####.....####.###..
        .##...####...####...###.
        .##....####.####.....##.
        ........#######.........
        .........#####..........
        ........................
        ........................
        ........................
        ........................
        """,
    )

    private val womb = Sprite.parse(
        """
        ........................
        .........######.........
        ......############......
        .....####......####.....
        ....###..........###....
        ...###............###...
        ..###..............###..
        ..##................##..
        ..##......####......##..
        .##.....########.....##.
        .##.....##....##.....##.
        .##....##......##....##.
        .##....##......##....##.
        .##....##......##....##.
        .##....##......##....##.
        ..##....##....##....##..
        ..##....########....##..
        ..###.....####.....###..
        ...###............###...
        ....###..........###....
        .....####......####.....
        ......############......
        .........######.........
        ........................
        """,
    )

    private val rain = Sprite.parse(
        """
        ........................
        ........................
        .........######.........
        .......##########.......
        ......###......###......
        .....###........##......
        .....##.........####....
        ...####..........####...
        ..####.............###..
        .###................###.
        .##..................##.
        .##..................##.
        .##..................##.
        .###................###.
        ..####################..
        ...##################...
        ........................
        ......##....##....##....
        ......##....##....##....
        .....##....##....##.....
        .....##....##....##.....
        ........................
        ........................
        ........................
        """,
    )

    private val fan = Sprite.parse(
        """
        ........................
        .......#####............
        ......#######...........
        ......##...##...........
        ......##...##...........
        ......##...##...........
        .......##..##.....####..
        .......##.##....#######.
        ........####..####...##.
        ........###...##.....##.
        ..............###....##.
        ..#####....##..########.
        .########..##....#####..
        .##....###..............
        .##.....##...###........
        .##...####..####........
        .#######....##.##.......
        ..####.....##..##.......
        ...........##...##......
        ...........##...##......
        ...........##...##......
        ...........#######......
        ............#####.......
        ........................
        """,
    )

    private val car = Sprite.parse(
        """
        ........................
        ........................
        ........................
        .....##############.....
        ....################....
        ...###............###...
        ...##..............##...
        ..###..............###..
        ..##................##..
        ..##................##..
        .######################.
        ########################
        ##....................##
        ##.###............###.##
        ##.###............###.##
        ##....................##
        ##....................##
        ########################
        ########################
        ..###..............###..
        ..###..............###..
        ........................
        ........................
        ........................
        """,
    )

    private val plane = Sprite.parse(
        """
        ...........##...........
        ..........####..........
        ..........####..........
        .........##..##.........
        .........##..##.........
        .........##..##.........
        .........##..##.........
        .........##..##.........
        .......####..####.......
        .....####......####.....
        ...####..........####...
        .####..............####.
        ###......##..##......###
        ##...######..######...##
        #######..##..##..#######
        .###.....##..##.....###.
        .........##..##.........
        ........###..###........
        .......###....###.......
        ......###......###......
        ......##..####..##......
        ......############......
        .......##......##.......
        ........................
        """,
    )

    val play = Sprite.parse(
        """
        .##.......
        ####......
        #####.....
        #######...
        #########.
        #########.
        #######...
        #####.....
        ####......
        .##.......
        """,
    )

    val pause = Sprite.parse(
        """
        .##....##.
        ####..####
        ####..####
        ####..####
        ####..####
        ####..####
        ####..####
        ####..####
        ####..####
        .##....##.
        """,
    )

    /** Arrows at rest and at each step of the stretch they do during a swipe. */
    val previous = List(ARROW_STEPS) { arrow(it, pointsLeft = true) }
    val next = List(ARROW_STEPS) { arrow(it, pointsLeft = false) }

    private fun arrow(stretch: Int, pointsLeft: Boolean): Sprite {
        val half = 3 + stretch
        val rows = (0 until half * 2).map { y ->
            val indent = minOf(y, half * 2 - 1 - y)
            val row = ".".repeat(indent) + "##" + ".".repeat(half - 1 - indent)
            if (pointsLeft) row.reversed() else row
        }
        return Sprite.parse(rows.joinToString("\n"))
    }

    /** The background button: a framed picture that gets struck through, from hidden to shown. */
    val background: List<Sprite> = run {
        val rows = """
            ...............
            .#############.
            #.............#
            #.........##..#
            #...#.....##..#
            #..###........#
            #.#####..#....#
            #.######.###..#
            #.###########.#
            #.............#
            .#############.
            ...............
        """.trimIndent().lines()
        (BACKGROUND_STEPS downTo 0).map { step ->
            val length = rows.size * step / BACKGROUND_STEPS
            val art = rows.mapIndexed { y, row ->
                // The line runs corner to corner, cuts the frame and wipes the picture out of it.
                val line = 1 + y + if (y >= rows.size / 2) 1 else 0
                val inFrame = y in 2 until rows.size - 2
                row.mapIndexed { x, c ->
                    when {
                        y >= length -> c
                        x == line -> '#'
                        x in line - 1..line + 1 || (inFrame && x in 1..row.length - 2) -> '.'
                        else -> c
                    }
                }.joinToString("")
            }
            Sprite.parse(art.joinToString("\n"))
        }
    }

    /** Opens the info page. */
    val info = Sprite.parse(
        """
        ....#####....
        ..##.....##..
        .#....#....#.
        .#.........#.
        #....##.....#
        #.....#.....#
        #.....#.....#
        #.....#.....#
        .#....#....#.
        .#...###...#.
        ..##.....##..
        ....#####....
        """,
    )

    val close = Sprite.parse(
        """
        ##.......##
        ###.....###
        .###...###.
        ..###.###..
        ...#####...
        ....###....
        ...#####...
        ..###.###..
        .###...###.
        ###.....###
        ##.......##
        """,
    )

    /** The two swipes, for the info page. */
    val swipeSideways = Sprite.parse(
        """
        ..##.......##..
        .##.........##.
        ##...........##
        ##...........##
        .##.........##.
        ..##.......##..
        """,
    )
    val swipeUpDown = Sprite.parse(
        """
        ..##..
        .####.
        ##..##
        #....#
        ......
        ......
        ......
        #....#
        ##..##
        .####.
        ..##..
        """,
    )

    /** Four-cell-wide timer digits. The colon is one cell wide. */
    private val digits = listOf(
        ".##.\n#..#\n#..#\n#..#\n.##.",
        "..#.\n.##.\n..#.\n..#.\n.###",
        "###.\n...#\n.##.\n#...\n####",
        "###.\n...#\n.##.\n...#\n###.",
        "#..#\n#..#\n####\n...#\n...#",
        "####\n#...\n###.\n...#\n###.",
        ".##.\n#...\n###.\n#..#\n.##.",
        "####\n...#\n..#.\n.#..\n.#..",
        ".##.\n#..#\n.##.\n#..#\n.##.",
        ".##.\n#..#\n.###\n...#\n.##.",
    ).map(Sprite::parse)
    private val colon = Sprite.parse(".\n#\n.\n#\n.")
    private val endless = Sprite.parse(".##...##.\n#..#.#..#\n#...#...#\n#..#.#..#\n.##...##.")

    /** Lays out a duration such as `7:59:59` or `∞`. Digits share one width, so a countdown never jitters. */
    fun duration(text: String): Sprite {
        val xs = ArrayList<Int>()
        val ys = ArrayList<Int>()
        var pen = 0
        for (c in text) {
            val glyph = when (c) {
                in '0'..'9' -> digits[c - '0']
                ':' -> colon
                '∞' -> endless
                else -> continue
            }
            for (i in 0 until glyph.size) {
                xs += pen + glyph.xs[i]
                ys += glyph.ys[i]
            }
            pen += (if (glyph === colon) 1 else glyph.width) + 2
        }
        return Sprite((pen - 2).coerceAtLeast(0), PixelGrid.DIGIT_HEIGHT, xs.toIntArray(), ys.toIntArray())
    }
}
