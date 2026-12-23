/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package vavi.sound.midi.sion;

import javax.sound.midi.Receiver;
import javax.sound.midi.ShortMessage;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;


/**
 * A key struck again while it is on, rendered without a line.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-12-22 nsano initial version <br>
 */
class SionRestrikeTest {

    @BeforeAll
    static void setup() {
        System.setProperty("org.si.sion.allowPluralDrivers", "true");
    }

    /** @return the rms */
    private static double render(SionSynthesizer synthesizer, double seconds) {
        int[][] buffer = new int[2][32];
        double sum = 0;
        int n = (int) (seconds * 44100 / 32);
        for (int i = 0; i < n; i++) {
            synthesizer.render(buffer, 32);
            for (int v : buffer[0]) sum += (double) v * v;
        }
        return Math.sqrt(sum / (n * 32));
    }

    /** an organ, which sounds as long as it is held */
    @Test
    void takesThePlaceOfTheNoteItHadUntilTheLastNoteOff() throws Exception {
        SionSynthesizer synthesizer = new SionSynthesizer();
        synthesizer.openRenderer();
        Receiver receiver = synthesizer.getReceiver();
        receiver.send(new ShortMessage(ShortMessage.PROGRAM_CHANGE, 0, 16, 0), -1);
        receiver.send(new ShortMessage(ShortMessage.NOTE_ON, 0, 60, 100), -1);
        render(synthesizer, .5);
        double once = render(synthesizer, .5);
        receiver.send(new ShortMessage(ShortMessage.NOTE_ON, 0, 60, 100), -1);
        render(synthesizer, .5);
        double twice = render(synthesizer, .5);
        assertTrue(once > 100, "silent: " + once);
        assertEquals(1, twice / once, .15);

        receiver.send(new ShortMessage(ShortMessage.NOTE_OFF, 0, 60, 0), -1);
        render(synthesizer, .5);
        assertEquals(1, render(synthesizer, .5) / once, .15);

        receiver.send(new ShortMessage(ShortMessage.NOTE_OFF, 0, 60, 0), -1);
        render(synthesizer, 1);
        assertTrue(render(synthesizer, .5) < once * .05);
        synthesizer.close();
    }
}
