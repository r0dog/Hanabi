package cn.hanabi.features;

import static org.junit.Assert.*;

import net.minecraft.util.BlockPos;
import net.minecraft.util.Vec3;
import org.junit.Test;

public class ScaffoldTest {
    @Test
    public void predictionUsesVelocityWhileExtensionFollowsInputForAFixedDistance() {
        Vec3 lead = Scaffold.lookAhead(false, .2, 0, 0, -1, 3);
        assertEquals(.6, lead.xCoord, 1e-8);
        assertEquals(0, lead.zCoord, 1e-8);
        Vec3 extend = Scaffold.lookAhead(true, .2, 0, 0, -1, 3);
        assertEquals(0, extend.xCoord, 1e-8);
        assertEquals(-3, extend.zCoord, 1e-8);
        assertEquals(3, Scaffold.lookAhead(true, .02, .02, 0, 0, 3).lengthVector(), 1e-6);
        assertEquals(0, Scaffold.lookAhead(true, 0, 0, 0, 0, 3).lengthVector(), 0);
    }

    @Test
    public void diagonalTravelVisitsNarrowCrossingsAndStopsAtFirstGap() {
        BlockPos gap = Scaffold.firstGap(-.05, .9, 20, new Vec3(.8, 0, .8), pos -> true);
        assertEquals(new BlockPos(0, 20, 0), gap);
        assertNull(Scaffold.firstGap(-.5, .5, 20, new Vec3(0, 0, 0), pos -> true));
    }
}
