package app.seewetter.scene

/** Hills, forest and meadow by column, and the firs in front of them: column of the trunk, row of the top, half the width. */
internal class Land(val hill: Curve, val treeline: Curve, val ground: Curve, val firs: List<IntArray>, val rightFirs: List<IntArray>) {
    companion object {
        /** That of the widget. Its pictures depend on every number and on the order of the firs. However wide a widget is, it goes on evenly at both sides. */
        val Widget = Land(
            hill = Curve(188 to 124, 204 to 113, 218 to 101, 232 to 95, 248 to 98, 275 to 92),
            treeline = Curve(0 to 121, 18 to 122, 40 to 128, 62 to 129, 84 to 132, 104 to 136, 128 to 136, 150 to 134, 168 to 131, 196 to 131, 230 to 124, 275 to 122),
            ground = Curve(0 to 189, 22 to 192, 40 to 199, 70 to 207, 108 to 212, 150 to 212, 200 to 209, 240 to 205, 275 to 200),
            firs = listOf(
                intArrayOf(2, 126, 5), intArrayOf(10, 131, 4), intArrayOf(17, 134, 3), intArrayOf(47, 132, 4), intArrayOf(53, 129, 5), intArrayOf(61, 122, 6), intArrayOf(70, 127, 5),
                intArrayOf(-9, 128, 5), intArrayOf(-20, 124, 6), intArrayOf(-31, 130, 4), intArrayOf(-44, 126, 5), intArrayOf(-58, 129, 5), intArrayOf(-70, 125, 6), intArrayOf(-84, 128, 5),
                intArrayOf(77, 133, 3), intArrayOf(82, 131, 4), intArrayOf(116, 134, 3), intArrayOf(121, 132, 4), intArrayOf(154, 135, 3), intArrayOf(160, 128, 5), intArrayOf(169, 117, 6), intArrayOf(175, 131, 4),
            ),
            rightFirs = listOf(
                intArrayOf(221, 112, 7), intArrayOf(233, 103, 9), intArrayOf(246, 106, 8), intArrayOf(258, 101, 9),
                intArrayOf(227, 104, 8), intArrayOf(239, 93, 10), intArrayOf(253, 99, 9), intArrayOf(265, 84, 12), intArrayOf(275, 96, 9), intArrayOf(222, 122, 5),
                intArrayOf(286, 90, 11), intArrayOf(298, 98, 9), intArrayOf(309, 87, 11), intArrayOf(322, 97, 9), intArrayOf(334, 91, 10), intArrayOf(347, 99, 9), intArrayOf(359, 93, 10),
            ),
        )

        /** That of a desktop, which looks further to both sides: the shores rise there and the forest closes the picture. */
        val Desktop = Widget.run {
            Land(
                hill = hill + listOf(345 to 92, 390 to 86, 440 to 74, 480 to 70),
                treeline = listOf(-180 to 108, -130 to 113, -85 to 119, -60 to 121) + treeline,
                ground = listOf(-190 to 176, -120 to 181, -70 to 189) + ground + listOf(345 to 200, 390 to 194, 470 to 186),
                firs = firs + listOf(
                    intArrayOf(-97, 122, 6), intArrayOf(-108, 127, 5), intArrayOf(-121, 118, 7), intArrayOf(-134, 124, 6), intArrayOf(-150, 120, 7), intArrayOf(-163, 126, 5), intArrayOf(-177, 119, 7),
                    intArrayOf(-191, 124, 6), intArrayOf(-206, 117, 7),
                ),
                rightFirs = rightFirs + listOf(
                    intArrayOf(372, 86, 11), intArrayOf(383, 97, 9), intArrayOf(396, 80, 12), intArrayOf(409, 92, 10), intArrayOf(421, 84, 11), intArrayOf(434, 74, 13), intArrayOf(448, 88, 11), intArrayOf(461, 78, 12), intArrayOf(475, 90, 10),
                    intArrayOf(488, 80, 12),
                ),
            )
        }

        private operator fun List<Pair<Int, Int>>.plus(curve: Curve) = Curve(*(this + curve.points).toTypedArray())
        private operator fun Curve.plus(more: List<Pair<Int, Int>>) = Curve(*(points + more).toTypedArray())
    }
}
