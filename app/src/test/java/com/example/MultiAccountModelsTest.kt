package com.example

import com.example.multiaccount.BrowserSlotState
import com.example.multiaccount.MultiAccountHubState
import com.example.multiaccount.MyTasksSnapshot
import com.example.multiaccount.SlotRunStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiAccountModelsTest {

  @Test
  fun slotReadyRequiresBothPrAndInstagramConnected() {
    val prOnly = BrowserSlotState(slotIndex = 1, prConnected = true, igConnected = false)
    val igOnly = BrowserSlotState(slotIndex = 2, prConnected = false, igConnected = true)
    val both = BrowserSlotState(slotIndex = 3, prConnected = true, igConnected = true)

    assertFalse(prOnly.isReady)
    assertFalse(igOnly.isReady)
    assertTrue(both.isReady)
  }

  @Test
  fun slotCooldownFormattingUsesMmSs() {
    val slot = BrowserSlotState(slotIndex = 1, cooldownRemainingSec = 125)
    assertEquals("02:05", slot.formattedCooldown)
  }

  @Test
  fun hubStateAggregatesReadyRunningFollowsAndLikes() {
    val slots = listOf(
      BrowserSlotState(
        slotIndex = 1,
        prConnected = true,
        igConnected = true,
        status = SlotRunStatus.RUNNING,
        followsDone = 14,
        likesDone = 2,
      ),
      BrowserSlotState(
        slotIndex = 2,
        prConnected = true,
        igConnected = true,
        status = SlotRunStatus.COOLING_DOWN,
        followsDone = 9,
        likesDone = 1,
        myTasksSnapshot = MyTasksSnapshot(verifyingCount = 12, lastCheckedAtMs = 1_000L),
      ),
      BrowserSlotState(slotIndex = 3, prConnected = false, igConnected = false),
      BrowserSlotState(slotIndex = 4, prConnected = true, igConnected = true, status = SlotRunStatus.READY),
    )

    val hub = MultiAccountHubState(slots = slots)
    assertEquals(3, hub.readySlotsCount)
    assertEquals(2, hub.runningSlotsCount)
    assertTrue(hub.isAnySlotRunning)
    assertEquals(23, hub.totalFollows)
    assertEquals(3, hub.totalLikes)
    assertTrue(slots[1].myTasksSnapshot.hasData)
  }
}
