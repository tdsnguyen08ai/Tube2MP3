package vn.tds.nhocxuongtan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldTest {
    private val dt = 1f / 60
    private fun run(w: World, skill: Float = 1f, limit: Float = 200f): World {
        val bot = Bot(w, skill)
        var t = 0f
        while (w.result == 0 && t < limit) { bot.play(dt); w.update(dt); w.events.clear(); t += dt }
        return w
    }

    @Test fun everyLevelCanBeCleared() {
        for (d in Diff.entries) for (l in 0 until Levels.COUNT) {
            val w = run(World(Levels.plan(l, d), d, seed = l))
            println("$d ${l + 1}: ${w.result} tim=${w.hearts} ${w.time.toInt()}s diem=${w.score} sao=${w.stars}")
            assertEquals("$d level ${l + 1}", 1, w.result)
            assertTrue("$d level ${l + 1} hearts ${w.hearts}", w.hearts >= 2)
            assertTrue("$d level ${l + 1} ${w.time}s", w.time in 58f..92f)
        }
    }

    @Test fun doingNothingLoses() {
        for (l in 0 until Levels.COUNT) {
            val w = World(Levels.plan(l, Diff.EASY), Diff.EASY)
            var t = 0f
            while (w.result == 0 && t < 200) { w.update(dt); t += dt }
            assertEquals("level ${l + 1}", -1, w.result)
        }
    }

    @Test fun holdingStanceForeverIsNotEnough() {
        val w = World(Levels.plan(8, Diff.NORMAL), Diff.NORMAL)
        var t = 0f
        while (w.result == 0 && t < 200) { w.hold(true, true, false); w.update(dt); t += dt }
        assertEquals(-1, w.result)
    }

    @Test fun tutorialTeachesFourMovesQuickly() {
        val w = run(World(Levels.tutorial, Diff.EASY, tutorial = true))
        println("huong dan ${w.time}s")
        assertEquals(1, w.result)
        assertEquals(3, w.hearts)
        assertTrue("${w.time}", w.time < 30f)
    }

    @Test fun endlessGetsHarder() {
        val good = run(World(Plan(emptyList(), 1f), Diff.NORMAL, endless = true), 1f, 120f)
        val poor = run(World(Plan(emptyList(), 1f), Diff.NORMAL, endless = true), .7f, 120f)
        println("vo tan gioi=${good.time}s diem=${good.score}, vung=${poor.time}s")
        assertTrue(good.time > 60f && poor.result == -1 && poor.time > 8f)
    }

    private fun one(kind: Kind) = World(Plan(listOf(Spawn(0f, kind, 1)), 1f), Diff.NORMAL)
    private fun until(w: World, stop: (World) -> Boolean) { var t = 0f; while (!stop(w) && t < 30) { w.update(dt); t += dt } }

    @Test fun likeOnlyWorksInReachAndOnTheRightSide() {
        val w = one(Kind.DEP)
        until(w) { it.friends.any { f -> f.d < 500 } }
        w.tap(1); assertEquals(0, w.combo)
        until(w) { it.friends[0].d < 180 }
        w.tap(-1); assertEquals(0, w.combo)
        w.tap(1); assertEquals(1, w.combo); assertEquals(2, w.stars)
    }

    @Test fun bigFriendNeedsStanceAndReleaseStomps() {
        val w = one(Kind.BINH)
        until(w) { it.friends.any { f -> f.d < 230 } }
        w.tap(1); assertTrue(w.events.any { it.type == Ev.NEED_STANCE })
        w.hold(false, false, true)
        until(w) { it.friends[0].st == St.STUN }
        repeat(15) { w.update(dt) }
        w.hold(false, false, false); w.update(dt)
        assertTrue(w.events.any { it.type == Ev.STOMP }); assertEquals(3, w.hearts)
    }

    @Test fun missCostsOneHeartNotMore() {
        val w = World(Plan(listOf(Spawn(0f, Kind.DEP, 1), Spawn(.1f, Kind.DEP, -1)), 1f), Diff.NORMAL)
        until(w) { it.hearts < 3 }
        repeat(40) { w.update(dt) }
        assertEquals(2, w.hearts)
    }

    @Test fun roarCheersEveryone() {
        val w = World(Plan((0..12).map { Spawn(it * .9f, Kind.DEP, 1) }, 1f), Diff.NORMAL)
        until(w) { x -> x.friends.firstOrNull { it.st == St.COME && it.d < 180 }?.let { x.tap(1) }; x.energy >= 100 }
        assertEquals(100f, w.energy)
        w.roar(); assertTrue(w.friends.none { it.st == St.COME }); assertEquals(0f, w.energy)
    }
}
