package com.flurben.flashbacknh.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;

import org.junit.jupiter.api.Test;

class VideoEncodersTest {

    @Test
    void onlyKnownPresetsReachFfmpeg() {
        String hostile = "medium\" first.mp4 -i payload -map 1:0 -c copy -f data planted.jar -preset \"fast";
        List<String> args = VideoEncoders.args(VideoEncoders.Choice.LIBX264, 18, hostile, 0);
        assertFalse(args.contains(hostile));
        assertEquals("medium", args.get(args.indexOf("-preset") + 1));
        assertEquals("medium", VideoEncoders.x264Preset(null));
        for (String preset : VideoEncoders.X264_PRESETS) {
            args = VideoEncoders.args(VideoEncoders.Choice.LIBX264, 18, preset, 0);
            assertEquals(preset, args.get(args.indexOf("-preset") + 1));
        }
    }

    @Test
    void sharedPresetsAreChecked() {
        ExportPreset p = new ExportPreset();
        p.x264Preset = "fast\" -y \"x";
        ExportSettings s = new ExportSettings();
        p.applyTo(s);
        assertEquals("medium", s.preset);
    }
}
