/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package vavi.sound.midi.sion;

import java.util.Arrays;
import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.Receiver;
import javax.sound.midi.ShortMessage;

import org.si.sion.SiONDriver;
import org.si.sion.sequencer.SiMMLTrack;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;


/**
 * The waves and the lengths of notes, rendered without a line, so it makes no sound.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-12-24 nsano initial version <br>
 */
class SionVoiceTest {

    private static final int RATE = 44100;

    private SionSynthesizer synthesizer;
    private Receiver receiver;

    @BeforeEach
    void setup() throws Exception {
        System.setProperty("org.si.sion.allowPluralDrivers", "true");
        // every note is played by the same operator
        System.setProperty("org.si.sion.maxPolyphony", "1");
        synthesizer = new SionSynthesizer();
        synthesizer.openRenderer();
        receiver = synthesizer.getReceiver();
    }

    @AfterEach
    void teardown() {
        synthesizer.close();
        System.clearProperty("org.si.sion.maxPolyphony");
    }

    private void send(int command, int channel, int data1, int data2) throws InvalidMidiDataException {
        receiver.send(new ShortMessage(command, channel, data1, data2), -1);
    }

    private int[] render(double seconds) {
        int[][] buffer = new int[2][(int) (seconds * RATE)];
        synthesizer.render(buffer, buffer[0].length);
        return buffer[0];
    }

    private static double rms(int[] samples) {
        return Math.sqrt(Arrays.stream(samples).mapToDouble(v -> (double) v * v).average().orElse(0));
    }

    private static int zeroCrossings(int[] samples) {
        int n = 0;
        for (int i = 1; i < samples.length; i++) if (samples[i] >= 0 != samples[i - 1] >= 0) n++;
        return n;
    }

    /** a drum with a sweep left its envelop to the operator, and the next note lost its wave */
    @Test
    void aNoteKeepsItsWaveAfterADrumOnTheSameOperator() throws Exception {
        send(ShortMessage.PROGRAM_CHANGE, 0, 40, 0);
        send(ShortMessage.NOTE_ON, 0, 75, 100);
        render(.5);
        double alone = rms(render(.2));
        send(ShortMessage.NOTE_OFF, 0, 75, 0);
        render(.5);

        send(ShortMessage.NOTE_ON, 9, 36, 100);
        render(.1);
        send(ShortMessage.NOTE_OFF, 9, 36, 0);
        render(.5);

        send(ShortMessage.NOTE_ON, 0, 75, 100);
        render(.5);
        double afterDrum = rms(render(.2));
        assertTrue(alone > 100, "silent: " + alone);
        assertEquals(1, afterDrum / alone, .1);
    }

    /** all the drums were sine waves */
    @Test
    void aSnareIsNoise() throws Exception {
        send(ShortMessage.NOTE_ON, 9, 38, 100);
        int[] snare = render(.1);
        assertTrue(rms(snare) > 100, "silent");
        assertTrue(zeroCrossings(snare) > 200, "tone: " + zeroCrossings(snare));
    }

    /** it was keyed off at once */
    @Test
    void aReverseCymbalSwells() throws Exception {
        send(ShortMessage.PROGRAM_CHANGE, 0, 119, 0);
        send(ShortMessage.NOTE_ON, 0, 61, 100);
        double early = rms(render(.4));
        render(.4);
        double late = rms(render(.4));
        assertTrue(late > 100, "silent: " + late);
        assertTrue(late > early * 4, early + " -> " + late);
    }

    /** @return where the note begins and how long it sounds, its release too, in seconds */
    private double[] sound(double seconds) {
        int[] samples = render(seconds);
        double peak = Arrays.stream(samples).map(Math::abs).max().orElse(0);
        assertTrue(peak > 100, "silent: " + peak);
        int first = 0, last = samples.length - 1;
        while (first < last && Math.abs(samples[first]) < peak / 4) first++;
        while (last > first && Math.abs(samples[last]) < peak / 4) last--;
        return new double[] {first / (double) RATE, (last - first) / (double) RATE};
    }

    /** events sent at once sound at the times their time stamps say, a buffer (6 ms) later at most */
    @Test
    void timeStampsMakeTheLength() throws Exception {
        receiver.send(new ShortMessage(ShortMessage.PROGRAM_CHANGE, 0, 80, 0), 0);
        receiver.send(new ShortMessage(ShortMessage.NOTE_ON, 0, 81, 100), 100_000);
        receiver.send(new ShortMessage(ShortMessage.NOTE_OFF, 0, 81, 0), 140_000);
        receiver.send(new ShortMessage(ShortMessage.NOTE_ON, 0, 81, 100), 600_000);
        receiver.send(new ShortMessage(ShortMessage.NOTE_OFF, 0, 81, 0), 740_000);
        double[] shorter = sound(.5);
        double[] longer = sound(.5);
        assertEquals(.105, shorter[0], .006);
        assertEquals(.105, longer[0], .006);
        assertEquals(.100, longer[1] - shorter[1], .005);
    }

    /** a note with event triggers was canceled, both its on and its off */
    @Test
    void eventTriggersDoNotCancelNotes() throws Exception {
        SiONDriver.mutex().getMidiModule().midiChannels[0].setEventTrigger(1, 1, 1);
        send(ShortMessage.PROGRAM_CHANGE, 0, 16, 0);
        send(ShortMessage.NOTE_ON, 0, 60, 100);
        render(.2);
        double on = rms(render(.2));
        assertTrue(on > 100, "note on canceled: " + on);
        send(ShortMessage.NOTE_OFF, 0, 60, 0);
        render(1);
        assertTrue(rms(render(.2)) < on * .05, "note off canceled");
    }

    /** a callback cancels a note by false only */
    @Test
    void aCallbackCancelsByFalse() {
        SiMMLTrack track = SiONDriver.mutex().newUserControlableTrack(100);
        track.setTrackCallback(t -> false, null);
        track.keyOn(60, 0, 0);
        assertEquals(0, rms(render(.2)));

        track.setTrackCallback(t -> true, t -> false);
        track.keyOn(60, 0, 0);
        double on = rms(render(.2));
        assertTrue(on > 100, "silent: " + on);
        track.keyOff(0, false);
        assertTrue(track.channel.isNoteOn());

        track.setTrackCallback(null, t -> true);
        track.keyOff(0, false);
        assertTrue(!track.channel.isNoteOn());
    }
}
