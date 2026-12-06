export async function coverColor(file: File): Promise<string | undefined> {
  if (typeof createImageBitmap === 'undefined') return;
  let image: ImageBitmap | undefined;
  try {
    image = await createImageBitmap(file, { resizeWidth: 32, resizeHeight: 32 });
    const canvas = document.createElement('canvas');
    canvas.width = 32; canvas.height = 32;
    const context = canvas.getContext('2d');
    if (!context) return;
    context.drawImage(image, 0, 0, 32, 32);
    const pixels = context.getImageData(0, 0, 32, 32).data;
    let red = 0; let green = 0; let blue = 0; let count = 0;
    for (let offset = 0; offset < pixels.length; offset += 4) {
      if (pixels[offset + 3]! < 128) continue;
      red += pixels[offset]!; green += pixels[offset + 1]!; blue += pixels[offset + 2]!; count++;
    }
    if (count) return `#${[red, green, blue].map(value => Math.round(value / count).toString(16).padStart(2, '0')).join('')}`;
  } catch { return; }
  finally { image?.close(); }
}
