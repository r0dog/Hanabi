package cn.hanabi.knife;

import com.google.gson.JsonParser;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class KnifeClipTest {
    @Test public void splitKeysUseIncomingAndOutgoingValues() {
        KnifeClip.Curve curve = new KnifeClip.Curve(new JsonParser().parse(
            "{'0':0,'1':{'pre':[1,2,3],'post':[4,5,6]},'2':[6,7,8]}"));
        float[] result = new float[3];
        curve.sample(.5f, result, 0);
        assertArrayEquals(new float[]{.5f,1,1.5f}, result, .0001f);
        curve.sample(1, result, 0);
        assertArrayEquals(new float[]{4,5,6}, result, .0001f);
        curve.sample(1.5f, result, 0);
        assertArrayEquals(new float[]{5,6,7}, result, .0001f);
    }

    @Test public void smoothKeysUseTheirNeighbours() {
        KnifeClip.Curve curve = new KnifeClip.Curve(new JsonParser().parse(
            "{'0':0,'1':{'post':1,'lerp_mode':'catmullrom'},'2':1,'3':0}"));
        float[] result = new float[3];
        curve.sample(1.5f, result, 0);
        assertEquals(1.125f, result[0], .0001f);
    }

    @Test public void clipWithoutExplicitLengthEndsAtLastKey() {
        KnifeClip clip = new KnifeClip(new JsonParser().parse(
            "{'bones':{'root':{'position':{'0':0,'1.25':2}}}}").getAsJsonObject(),
            Collections.singletonMap("root", 0), new net.minecraft.util.ResourceLocation("probe:knife"));
        assertEquals(1.25f, clip.duration, 0);
    }

    @Test public void emptyIdleTrackPreservesBasePose() {
        KnifeClip clip = new KnifeClip(new JsonParser().parse("{'loop':true}").getAsJsonObject(),
            Collections.singletonMap("root", 0), new net.minecraft.util.ResourceLocation("wtyj:future_butterfly"));
        float[] pose = {0,1,2,3,4,5,1,1,1};
        float[] before = pose.clone();
        clip.apply(pose, 0);
        assertArrayEquals(before, pose, 0);
    }
}
