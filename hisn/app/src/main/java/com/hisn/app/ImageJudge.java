package com.hisn.app;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.List;
import org.tensorflow.lite.Interpreter;

/** Runs the NSFW image model on this phone. Pictures are neither stored nor sent. */
final class ImageJudge implements AutoCloseable {
    private static final int SIZE = 224;
    // Output order of the model: drawing, hentai, neutral, porn, sexy.
    private static final int HENTAI = 1;
    private static final int PORN = 3;
    private static final int SEXY = 4;

    private final Interpreter model;
    private final ByteBuffer input =
        ByteBuffer.allocateDirect(SIZE * SIZE * 3 * 4).order(ByteOrder.nativeOrder());
    private final int[] pixels = new int[SIZE * SIZE];

    ImageJudge(Context context) throws IOException {
        try (AssetFileDescriptor f = context.getAssets().openFd("nsfw.tflite");
             FileInputStream in = new FileInputStream(f.getFileDescriptor())) {
            model = new Interpreter(
                in.getChannel().map(FileChannel.MapMode.READ_ONLY, f.getStartOffset(), f.getLength()),
                new Interpreter.Options().setNumThreads(2));
        }
    }

    /** Looks at the whole screen in large squares, then in small ones for grids of thumbnails. */
    boolean isIndecent(Bitmap screen) {
        int side = Math.min(screen.getWidth(), screen.getHeight());
        for (int[] at : squares(screen.getWidth(), screen.getHeight(), side)) {
            if (crossesLine(score(screen, at, side), true)) return true;
        }
        for (int[] at : squares(screen.getWidth(), screen.getHeight(), side / 2)) {
            if (crossesLine(score(screen, at, side / 2), false)) return true;
        }
        return false;
    }

    /** A small crop shows less context, so the model has to be surer of it. */
    static boolean crossesLine(float[] p, boolean large) {
        float explicit = p[PORN] + p[HENTAI];
        return large ? explicit >= 0.80f || p[SEXY] >= 0.92f : explicit >= 0.92f;
    }

    /** Corners (x, y) of the fewest evenly spaced squares that cover the area. */
    static List<int[]> squares(int width, int height, int side) {
        List<int[]> all = new ArrayList<>();
        int columns = (width + side - 1) / side;
        int rows = (height + side - 1) / side;
        for (int r = 0; r < rows; r++) {
            int y = rows == 1 ? 0 : (height - side) * r / (rows - 1);
            for (int c = 0; c < columns; c++) {
                int x = columns == 1 ? 0 : (width - side) * c / (columns - 1);
                all.add(new int[] {x, y});
            }
        }
        return all;
    }

    private float[] score(Bitmap screen, int[] at, int side) {
        Bitmap crop = Bitmap.createBitmap(screen, at[0], at[1], side, side);
        Bitmap small = Bitmap.createScaledBitmap(crop, SIZE, SIZE, true);
        small.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE);
        input.rewind();
        for (int p : pixels) {
            input.putFloat((p >> 16 & 0xff) / 255f);
            input.putFloat((p >> 8 & 0xff) / 255f);
            input.putFloat((p & 0xff) / 255f);
        }
        input.rewind();
        float[][] out = new float[1][5];
        model.run(input, out);
        return out[0];
    }

    @Override
    public void close() {
        model.close();
    }
}
