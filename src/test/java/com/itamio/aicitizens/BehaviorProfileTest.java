package com.itamio.aicitizens;

import com.itamio.aicitizens.generalization.BehaviorProfile;
import com.itamio.aicitizens.generalization.LocalGeneralizer;
import com.itamio.aicitizens.recording.RecordingData;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class BehaviorProfileTest {
    private static BehaviorProfile valid() {
        BehaviorProfile profile = new BehaviorProfile();
        profile.id = "test_profile";
        profile.name = "Test";
        profile.home = new BehaviorProfile.Location(0, 64, 0, 0);
        profile.regions.add(new BehaviorProfile.Region("area", -8, 56, -8, 8, 72, 8, 0));
        List<String> targets = new ArrayList<String>();
        targets.add("minecraft:stone");
        profile.goals.add(new BehaviorProfile.Goal("mine", "area", targets, 8, 3, 0.2D));
        profile.goals.add(new BehaviorProfile.Goal("return_home", "", null, 1, 1, 0.1D));
        profile.namePool.add("Tom12");
        return profile;
    }

    @Test
    public void regionNormalizesAndContains() {
        BehaviorProfile.Region region = new BehaviorProfile.Region("r", 10, 10, 10, 0, 0, 0, 0);
        assertEquals(0, region.minX);
        assertEquals(10, region.maxX);
        assertEquals(11 * 11 * 11, region.volume());
        assertTrue(region.contains(5, 5, 5));
        assertFalse(region.contains(11, 5, 5));
    }

    @Test
    public void validProfilePasses() {
        assertTrue(valid().validate(4_000_000).isEmpty());
    }

    @Test
    public void rejectsOversizedRegionAndUnknownGoal() {
        BehaviorProfile profile = valid();
        profile.regions.add(new BehaviorProfile.Region("huge", -5000, 0, -5000, 5000, 255, 5000, 0));
        profile.goals.add(new BehaviorProfile.Goal("explode", "area", null, 1, 1, 0.0D));
        List<String> errors = profile.validate(4_000_000);
        assertFalse(errors.isEmpty());
    }

    @Test
    public void repairFixesModelOutput() {
        BehaviorProfile profile = new BehaviorProfile();
        profile.name = "A model profile";
        profile.id = "Not A Valid Id!!";
        profile.regions.add(new BehaviorProfile.Region("", 0, 60, 0, 10, 70, 10, 0));
        List<String> targets = new ArrayList<String>();
        targets.add("minecraft:stone");
        targets.add("not a block id");
        profile.goals.add(new BehaviorProfile.Goal("mine", "missing_region", targets, 99999, 500, 7.0D));
        profile.goals.add(new BehaviorProfile.Goal("nonsense", "", null, 1, 1, 0.0D));
        profile.namePool.add("h128g102");
        profile.namePool.add("Tom12");
        profile.pauseTicksMin = -5;
        profile.pauseTicksMax = 999999;
        List<String> warnings = profile.repair(4_000_000);
        assertFalse(warnings.isEmpty());
        assertTrue(profile.validate(4_000_000).isEmpty());
        assertEquals("Tom12", profile.namePool.get(0));
        assertTrue(profile.id.matches("[a-z0-9][a-z0-9_-]*"));
        assertTrue(profile.goals.size() >= 1);
        assertEquals(1, profile.goals.get(0).countPerCycle <= 4096 ? 1 : 0);
    }

    @Test
    public void seededGoalChoiceIsDeterministic() {
        BehaviorProfile profile = valid();
        BehaviorProfile.Goal one = profile.pickGoal(new Random(5));
        BehaviorProfile.Goal two = profile.pickGoal(new Random(5));
        assertNotNull(one);
        assertEquals(one.type, two.type);
    }

    @Test
    public void jsonRoundTrip() {
        BehaviorProfile profile = valid();
        String json = profile.toJson();
        BehaviorProfile parsed = BehaviorProfile.fromJson(json);
        assertEquals(profile.id, parsed.id);
        assertEquals(profile.regions.size(), parsed.regions.size());
        assertEquals(profile.goals.get(0).targets.get(0), parsed.goals.get(0).targets.get(0));
    }

    @Test
    public void localGeneralizerProducesExecutableProfile() {
        RecordingData data = new RecordingData();
        data.owner = "Steve";
        data.startX = 100;
        data.startY = 64;
        data.startZ = 100;
        data.dim = 0;
        data.events.add(com.itamio.aicitizens.recording.RecordedEvent.at("break", 1, 0, 101, 63, 101));
        BehaviorProfile derived = LocalGeneralizer.derive(data, "dug stone at the quarry", "quarry_profile", new Random(2));
        assertTrue(derived.validate(4_000_000).isEmpty());
        assertFalse(derived.goals.isEmpty());
        assertFalse(derived.namePool.isEmpty());
        assertEquals("Dug Stone At The Quarry", derived.name);
    }
}
