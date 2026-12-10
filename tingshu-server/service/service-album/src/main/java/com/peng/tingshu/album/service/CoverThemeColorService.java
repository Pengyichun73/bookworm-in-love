package com.peng.tingshu.album.service;

import org.springframework.stereotype.Service;
import java.awt.image.BufferedImage;
import java.util.Locale;

@Service
public class CoverThemeColorService {
    public record Theme(String themeColor, String stickyColor) {}
    public static final Theme DEFAULT = new Theme("#2a3e4a", "#1b2932");

    public Theme extract(BufferedImage image) {
        double[] average = new double[3];
        double[] vibrant = new double[3];
        double totalWeight = 0;
        int count = 0;
        for (int row = 0; row < 36; row++) {
            for (int column = 0; column < 36; column++) {
                int pixel = image.getRGB(Math.min(image.getWidth() - 1, column * image.getWidth() / 36),
                        Math.min(image.getHeight() - 1, row * image.getHeight() / 36));
                if ((pixel >>> 24) < 128) continue;
                double[] channels = {(pixel >> 16) & 255, (pixel >> 8) & 255, pixel & 255};
                double[] hsl = hsl(channels);
                double weight = hsl[1] > .16 && hsl[2] > .12 && hsl[2] < .82
                        ? hsl[1] * hsl[1] * (1 - Math.abs(hsl[2] - .45)) : 0;
                for (int channel = 0; channel < 3; channel++) {
                    average[channel] += channels[channel];
                    vibrant[channel] += channels[channel] * weight;
                }
                count++;
                totalWeight += weight;
            }
        }
        if (count == 0) return DEFAULT;
        double[] channels = new double[3];
        for (int channel = 0; channel < 3; channel++) channels[channel] = totalWeight > 0 ? vibrant[channel] / totalWeight : average[channel] / count;
        return theme(channels);
    }

    public Theme fromHex(String color) {
        if (color == null || !color.matches("#[a-fA-F0-9]{6}")) return DEFAULT;
        return theme(new double[]{Integer.parseInt(color.substring(1, 3), 16), Integer.parseInt(color.substring(3, 5), 16), Integer.parseInt(color.substring(5, 7), 16)});
    }

    private Theme theme(double[] channels) {
        double[] hsl = hsl(channels);
        double saturation = Math.max(.24, Math.min(.62, hsl[1]));
        double lightness = Math.max(.20, Math.min(.36, hsl[2]));
        while (contrast(rgb(hsl[0], saturation, lightness)) < 4.5 && lightness > .20) lightness = Math.max(.20, lightness - .01);
        return new Theme(hex(rgb(hsl[0], saturation, lightness)), hex(rgb(hsl[0], saturation, Math.max(.14, lightness * .72))));
    }

    private double[] hsl(double[] channels) {
        double red = channels[0] / 255, green = channels[1] / 255, blue = channels[2] / 255;
        double maximum = Math.max(red, Math.max(green, blue));
        double minimum = Math.min(red, Math.min(green, blue));
        double difference = maximum - minimum;
        double lightness = (maximum + minimum) / 2;
        if (difference == 0) return new double[]{0, 0, lightness};
        double hue = maximum == red ? ((green - blue) / difference + 6) % 6
                : maximum == green ? (blue - red) / difference + 2 : (red - green) / difference + 4;
        return new double[]{hue / 6, difference / (1 - Math.abs(2 * lightness - 1)), lightness};
    }

    private int[] rgb(double hue, double saturation, double lightness) {
        int[] channels = new int[3];
        int[] offsets = {0, 8, 4};
        for (int channel = 0; channel < 3; channel++) {
            double phase = (offsets[channel] + hue * 12) % 12;
            channels[channel] = (int) Math.round(255 * (lightness - saturation * Math.min(lightness, 1 - lightness)
                    * Math.max(-1, Math.min(Math.min(phase - 3, 9 - phase), 1))));
        }
        return channels;
    }

    private double contrast(int[] channels) {
        double[] weights = {.2126, .7152, .0722};
        double luminance = 0;
        for (int channel = 0; channel < 3; channel++) {
            double value = channels[channel] / 255.0;
            luminance += weights[channel] * (value <= .04045 ? value / 12.92 : Math.pow((value + .055) / 1.055, 2.4));
        }
        return 1.05 / (luminance + .05);
    }

    private String hex(int[] channels) {
        return String.format(Locale.ROOT, "#%02x%02x%02x", channels[0], channels[1], channels[2]);
    }
}
