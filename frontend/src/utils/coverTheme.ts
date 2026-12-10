export interface CoverTheme {
  themeColor: string;
  stickyColor: string;
}

export const defaultCoverTheme: CoverTheme = { themeColor: '#2a3e4a', stickyColor: '#1b2932' };
export const isThemeColor = (value: unknown): value is string => typeof value === 'string' && /^#[0-9a-f]{6}$/i.test(value);
const clamp = (value: number, minimum: number, maximum: number) => Math.max(minimum, Math.min(maximum, value));

function toHsl(red: number, green: number, blue: number): [number, number, number] {
  const channels = [red / 255, green / 255, blue / 255];
  const maximum = Math.max(...channels);
  const minimum = Math.min(...channels);
  const difference = maximum - minimum;
  const lightness = (maximum + minimum) / 2;
  if (!difference) return [0, 0, lightness];
  const saturation = difference / (1 - Math.abs(2 * lightness - 1));
  const hue = maximum === channels[0] ? ((channels[1]! - channels[2]!) / difference + 6) % 6
    : maximum === channels[1] ? (channels[2]! - channels[0]!) / difference + 2
      : (channels[0]! - channels[1]!) / difference + 4;
  return [hue / 6, saturation, lightness];
}

function fromHsl(hue: number, saturation: number, lightness: number): number[] {
  return [0, 8, 4].map(offset => {
    const phase = (offset + hue * 12) % 12;
    return Math.round(255 * (lightness - saturation * Math.min(lightness, 1 - lightness) * Math.max(-1, Math.min(phase - 3, 9 - phase, 1))));
  });
}

function hex(channels: number[]): string {
  return '#' + channels.map(channel => clamp(Math.round(channel), 0, 255).toString(16).padStart(2, '0')).join('');
}

function whiteContrast(channels: number[]): number {
  const linear = channels.map(channel => channel / 255).map(channel => channel <= .04045 ? channel / 12.92 : ((channel + .055) / 1.055) ** 2.4);
  return 1.05 / (.2126 * linear[0]! + .7152 * linear[1]! + .0722 * linear[2]! + .05);
}

export function themeFromRgb(red: number, green: number, blue: number): CoverTheme {
  const [hue, rawSaturation, rawLightness] = toHsl(red, green, blue);
  const saturation = clamp(rawSaturation, .24, .62);
  let lightness = clamp(rawLightness, .20, .36);
  while (whiteContrast(fromHsl(hue, saturation, lightness)) < 4.5 && lightness > .20) lightness = Math.max(.20, lightness - .01);
  return { themeColor: hex(fromHsl(hue, saturation, lightness)), stickyColor: hex(fromHsl(hue, saturation, Math.max(.14, lightness * .72))) };
}

export function themeFromHex(color: string): CoverTheme {
  return isThemeColor(color) ? themeFromRgb(parseInt(color.slice(1, 3), 16), parseInt(color.slice(3, 5), 16), parseInt(color.slice(5, 7), 16)) : defaultCoverTheme;
}

export function extractCoverTheme(pixels: Uint8ClampedArray): CoverTheme | undefined {
  const average = [0, 0, 0];
  const vibrant = [0, 0, 0];
  let count = 0;
  let totalWeight = 0;
  for (let offset = 0; offset + 3 < pixels.length; offset += 4) {
    if (pixels[offset + 3]! < 128) continue;
    const channels = [pixels[offset]!, pixels[offset + 1]!, pixels[offset + 2]!];
    const [, saturation, lightness] = toHsl(channels[0]!, channels[1]!, channels[2]!);
    const weight = saturation > .16 && lightness > .12 && lightness < .82 ? saturation ** 2 * (1 - Math.abs(lightness - .45)) : 0;
    channels.forEach((channel, index) => { average[index]! += channel; vibrant[index]! += channel * weight; });
    count++;
    totalWeight += weight;
  }
  if (!count) return;
  const channels = totalWeight ? vibrant.map(channel => channel / totalWeight) : average.map(channel => channel / count);
  return themeFromRgb(channels[0]!, channels[1]!, channels[2]!);
}
