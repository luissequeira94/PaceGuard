package dev.paceguard.shared.intervals

import dev.paceguard.shared.engine.HeartRateZoneCalculator
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.BlockType
import dev.paceguard.shared.model.DataSourceTag
import dev.paceguard.shared.model.IntervalBlock
import dev.paceguard.shared.model.RepeatGroup
import dev.paceguard.shared.model.SOURCE_INTERVALS_ICU
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntervalsIcuMapperTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Test
    fun `maps 7-zone Run sportSettings and wellness into 5-zone PaceGuard profile`() {
        val athleteJson = """
            {
              "id": "i12345",
              "name": "Alex Runner",
              "icu_weight": 71.4,
              "icu_resting_hr": 52,
              "sportSettings": [
                {
                  "id": 10,
                  "types": ["Ride", "VirtualRide"],
                  "lthr": 165,
                  "max_hr": 185,
                  "hr_zones": [130, 145, 158, 168, 174, 180, 185]
                },
                {
                  "id": 20,
                  "types": ["Run", "TrailRun"],
                  "lthr": 172,
                  "max_hr": 192,
                  "hr_zones": [134, 151, 163, 172, 179, 185, 192],
                  "threshold_pace": 3.5714,
                  "pace_units": "MINS_KM",
                  "pace_zones": [75.0, 88.0, 95.0, 102.0, 108.0]
                }
              ]
            }
        """.trimIndent()

        val wellnessJson = """
            {
              "id": "2026-12-05",
              "weight": 69.8,
              "restingHR": 50
            }
        """.trimIndent()

        val athleteDto = json.decodeFromString<IntervalsAthleteDto>(athleteJson)
        val wellnessDto = json.decodeFromString<IntervalsWellnessDto>(wellnessJson)

        val baseProfile = AthleteProfile(
            age = 34,
            heightCm = 178,
            targetCadenceFloorSpm = 166,
            strideLengthCeilingMeters = 1.20,
            primaryGoal = "Half Marathon"
        )
        val baseZones = HeartRateZoneCalculator.calculateKarvonenZones(baseProfile.restingHr, baseProfile.maxHr)

        val (mappedProfile, mappedZones) = IntervalsIcuMapper.mapProfileAndZones(
            currentProfile = baseProfile,
            currentZones = baseZones,
            athlete = athleteDto,
            wellness = wellnessDto,
            nowEpochMs = 1700000000000L
        )

        assertEquals(69.8, mappedProfile.weightKg, 0.01)
        assertEquals(DataSourceTag.INTERVALS_ICU, mappedProfile.weightSource)
        assertEquals(50, mappedProfile.restingHr)
        assertEquals(DataSourceTag.INTERVALS_ICU, mappedProfile.restingHrSource)
        assertEquals(192, mappedProfile.maxHr)
        assertEquals(172, mappedProfile.lthrBpm)
        assertEquals(280, mappedProfile.thresholdPaceSecPerKm) // 1000 / 3.5714 ≈ 280s (4:40/km)
        assertEquals(34, mappedProfile.age)
        assertEquals(166, mappedProfile.targetCadenceFloorSpm)

        assertTrue(mappedZones.isManualOverride)
        assertEquals("INTERVALS.ICU", mappedZones.sourceLabel)
        assertEquals(134, mappedZones.z1.maxBpm)
        assertEquals(135, mappedZones.z2.minBpm)
        assertEquals(151, mappedZones.z2.maxBpm)
        assertEquals(163, mappedZones.z3.maxBpm)
        assertEquals(172, mappedZones.z4.maxBpm)
        assertEquals(173, mappedZones.z5.minBpm)
        assertEquals(192, mappedZones.z5.maxBpm)
    }

    @Test
    fun `maps planned running workout_doc with repeats, nested repeats, resolved hr, pace, and cadence`() {
        val eventJson = """
            {
              "id": 9876543,
              "category": "WORKOUT",
              "type": "Run",
              "start_date_local": "2026-12-06T07:30:00",
              "name": "Threshold Cruise 4x1k",
              "description": "Warmup, 4x1km @ threshold, cooldown",
              "workout_doc": {
                "lthr": 172,
                "max_hr": 192,
                "threshold_pace": 3.5714,
                "pace_units": "MINS_KM",
                "steps": [
                  {
                    "text": "Easy Warmup",
                    "duration": 600,
                    "warmup": true,
                    "hr": { "units": "hr_zone", "value": 2 },
                    "_hr": { "start": 135.0, "end": 151.0, "units": "bpm" },
                    "_pace": { "start": 3.0, "end": 3.2, "units": "m/s" }
                  },
                  {
                    "reps": 4,
                    "text": "Cruise 4x",
                    "steps": [
                      {
                        "text": "1km Threshold",
                        "distance": 1000,
                        "pace": { "units": "%pace", "start": 98.0, "end": 102.0 },
                        "_pace": { "start": 275.0, "end": 285.0, "units": "secs/km" },
                        "_hr": { "start": 164.0, "end": 172.0, "units": "bpm" },
                        "cadence": { "start": 88.0, "end": 92.0, "units": "rpm" }
                      },
                      {
                        "reps": 1,
                        "steps": [
                          {
                            "text": "Jog recovery",
                            "duration": 90,
                            "_hr": { "end": 145.0, "units": "bpm" }
                          }
                        ]
                      }
                    ]
                  },
                  {
                    "text": "Cooldown jog",
                    "duration": 300,
                    "cooldown": true,
                    "hr": { "units": "%lthr", "value": 80.0 }
                  }
                ]
              }
            }
        """.trimIndent()

        val event = json.decodeFromString<IntervalsEventDto>(eventJson)
        val profile = AthleteProfile(restingHr = 50, maxHr = 192, lthrBpm = 172, thresholdPaceSecPerKm = 280)
        val zones = HeartRateZoneCalculator.calculateKarvonenZones(50, 192)

        val plan = IntervalsIcuMapper.mapEventToWorkoutPlan(
            event = event,
            profile = profile,
            zones = zones,
            nowEpochMs = 1700000000000L
        )

        assertNotNull(plan)
        plan!!
        assertEquals("icu_9876543", plan.id)
        assertEquals("Threshold Cruise 4x1k", plan.name)
        assertEquals("2026-12-06", plan.scheduledDateIso)
        assertEquals(SOURCE_INTERVALS_ICU, plan.externalSource)
        assertEquals("9876543", plan.externalId)
        assertEquals(3, plan.elements.size)

        val warmup = plan.elements[0] as IntervalBlock
        assertEquals(BlockType.WARMUP, warmup.type)
        assertEquals(BlockTrigger.DurationTrigger(600), warmup.trigger)
        assertEquals(151, warmup.hrCeilingBpm)
        assertEquals(2, warmup.targetZone)
        assertNotNull(warmup.paceWindow)
        assertEquals(313, warmup.paceWindow!!.minSecPerKm) // 1000 / 3.2 ≈ 312.5 -> 313
        assertEquals(333, warmup.paceWindow!!.maxSecPerKm) // 1000 / 3.0 ≈ 333.3 -> 333

        val repeat = plan.elements[1] as RepeatGroup
        assertEquals(4, repeat.repetitions)
        assertEquals(2, repeat.blocks.size)

        val repRun = repeat.blocks[0]
        assertEquals(BlockType.RUN, repRun.type)
        assertEquals(BlockTrigger.DistanceTrigger(1000.0), repRun.trigger)
        assertEquals(275, repRun.paceWindow?.minSecPerKm)
        assertEquals(285, repRun.paceWindow?.maxSecPerKm)
        assertEquals(172, repRun.hrCeilingBpm)
        assertEquals(176, repRun.cadenceFloorSpm) // 88 rpm * 2 = 176 spm

        val repRec = repeat.blocks[1]
        assertEquals(BlockType.RECOVERY, repRec.type)
        assertEquals(BlockTrigger.DurationTrigger(90), repRec.trigger)
        assertEquals(145, repRec.hrCeilingBpm)

        val cooldown = plan.elements[2] as IntervalBlock
        assertEquals(BlockType.COOLDOWN, cooldown.type)
        assertEquals(BlockTrigger.DurationTrigger(300), cooldown.trigger)
        assertEquals(138, cooldown.hrCeilingBpm) // 80% of 172 = 137.6 -> 138
    }

    @Test
    fun `skips non-running events and falls back cleanly for unstructured runs`() {
        val rideEvent = IntervalsEventDto(
            id = 111L,
            category = "WORKOUT",
            type = "Ride",
            start_date_local = "2026-12-07T08:00:00",
            name = "Sweetspot Bike"
        )
        val unstructuredRun = IntervalsEventDto(
            id = 222L,
            category = "WORKOUT",
            type = "TrailRun",
            start_date_local = "2026-12-08T09:00:00",
            name = "Easy Trail",
            moving_time = 2700.0
        )

        val profile = AthleteProfile()
        val zones = HeartRateZoneCalculator.calculateKarvonenZones(profile.restingHr, profile.maxHr)

        assertNull(IntervalsIcuMapper.mapEventToWorkoutPlan(rideEvent, profile, zones))

        val mappedTrail = IntervalsIcuMapper.mapEventToWorkoutPlan(unstructuredRun, profile, zones)
        assertNotNull(mappedTrail)
        assertEquals("2026-12-08", mappedTrail!!.scheduledDateIso)
        assertEquals(1, mappedTrail.elements.size)
        val block = mappedTrail.elements.first() as IntervalBlock
        assertEquals(BlockTrigger.DurationTrigger(2700), block.trigger)
    }

    @Test
    fun `handles explicit JSON nulls on pace_zones, hr_zones, hr_zone_names, steps, and float HR values`() {
        val strictJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }
        val athleteWithNulls = """
            {
              "id": null,
              "name": "Null Fields Runner",
              "icu_resting_hr": 51.0,
              "sportSettings": [
                {
                  "id": 1,
                  "types": ["Ride"],
                  "lthr": 162.0,
                  "max_hr": 182.0,
                  "hr_zones": null,
                  "hr_zone_names": null,
                  "pace_zones": null
                },
                {
                  "id": 2,
                  "types": ["Run"],
                  "lthr": 172.0,
                  "max_hr": 191.0,
                  "hr_zones": [134, 150, 162, 172, 191],
                  "hr_zone_names": null,
                  "pace_zones": null,
                  "threshold_pace": 3.5
                }
              ]
            }
        """.trimIndent()

        val eventWithNullSteps = """
            {
              "id": 555,
              "category": "WORKOUT",
              "type": "Run",
              "start_date_local": "2026-12-09T06:00:00",
              "name": "Recovery Jog",
              "moving_time": 1800.0,
              "workout_doc": {
                "lthr": 172.0,
                "max_hr": 191.0,
                "steps": null
              }
            }
        """.trimIndent()

        val athleteDto = strictJson.decodeFromString<IntervalsAthleteDto>(athleteWithNulls)
        val eventDto = strictJson.decodeFromString<IntervalsEventDto>(eventWithNullSteps)

        val baseProfile = AthleteProfile()
        val baseZones = HeartRateZoneCalculator.calculateKarvonenZones(baseProfile.restingHr, baseProfile.maxHr)
        val (mappedProfile, mappedZones) = IntervalsIcuMapper.mapProfileAndZones(baseProfile, baseZones, athleteDto)

        assertEquals(51, mappedProfile.restingHr)
        assertEquals(172, mappedProfile.lthrBpm)
        assertEquals(191, mappedProfile.maxHr)
        assertEquals(286, mappedProfile.thresholdPaceSecPerKm)
        assertEquals("INTERVALS.ICU", mappedZones.sourceLabel)

        val plan = IntervalsIcuMapper.mapEventToWorkoutPlan(eventDto, mappedProfile, mappedZones)
        assertNotNull(plan)
        assertEquals(1, plan!!.elements.size)
        val fallback = plan.elements.first() as IntervalBlock
        assertEquals(BlockTrigger.DurationTrigger(1800), fallback.trigger)
    }

    @Test
    fun `maps unscheduled Intervals library running workouts and folder labels while skipping non-run`() {
        val libraryJson = """
            [
              {
                "id": 4401,
                "folder_id": 77,
                "type": "Run",
                "name": "Z2 Builder 45m",
                "description": "Stay relaxed",
                "moving_time": 2700,
                "workout_doc": {
                  "steps": [
                    {
                      "text": "Warmup",
                      "duration": 600,
                      "warmup": true,
                      "hr": { "units": "%lthr", "start": 70.0, "end": 78.0 }
                    },
                    {
                      "text": "Steady Z2",
                      "duration": 2100,
                      "hr": { "units": "hr_zone", "value": 2 },
                      "pace": { "units": "%pace", "start": 80.0, "end": 88.0 }
                    }
                  ]
                }
              },
              {
                "id": 4402,
                "folder_id": 77,
                "type": "Ride",
                "name": "Recovery Spin",
                "moving_time": 1800
              },
              {
                "id": 4403,
                "type": "TrailRun",
                "name": "Unstructured Trail Hill",
                "moving_time": 3600
              }
            ]
        """.trimIndent()

        val dtos = json.decodeFromString<List<IntervalsLibraryWorkoutDto>>(libraryJson)
        val profile = AthleteProfile(restingHr = 50, maxHr = 190, lthrBpm = 170, thresholdPaceSecPerKm = 280)
        val zones = HeartRateZoneCalculator.calculateKarvonenZones(50, 190)

        val mapped0 = IntervalsIcuMapper.mapLibraryWorkoutToWorkoutPlan(
            workout = dtos[0],
            profile = profile,
            zones = zones,
            folderName = "Base Plan",
            nowEpochMs = 1700000000000L
        )
        assertNotNull(mapped0)
        mapped0!!
        assertEquals("icu_lib_4401", mapped0.id)
        assertEquals("lib_4401", mapped0.externalId)
        assertEquals(SOURCE_INTERVALS_ICU, mapped0.externalSource)
        assertNull(mapped0.scheduledDateIso)
        assertEquals("[Base Plan] Stay relaxed", mapped0.description)
        assertEquals(2, mapped0.elements.size)

        val block2 = mapped0.elements[1] as IntervalBlock
        assertEquals(2, block2.targetZone)
        assertNotNull(block2.hrCeilingBpm)
        assertNotNull(block2.paceWindow)

        // Ride workout skipped
        assertNull(IntervalsIcuMapper.mapLibraryWorkoutToWorkoutPlan(dtos[1], profile, zones))

        // Unstructured TrailRun maps with duration fallback
        val mappedTrail = IntervalsIcuMapper.mapLibraryWorkoutToWorkoutPlan(dtos[2], profile, zones)
        assertNotNull(mappedTrail)
        assertNull(mappedTrail!!.scheduledDateIso)
        assertEquals(1, mappedTrail.elements.size)
        assertEquals(BlockTrigger.DurationTrigger(3600), (mappedTrail.elements[0] as IntervalBlock).trigger)
    }
}
