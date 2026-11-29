/**
 * Normalizes a user or bot avatar image to a square-ish data URL (max 192px, <= 48KB).
 */
export async function resizeImageToDataUrl(
  file: File,
  maxDim = 192,
  maxChars = 48_000,
): Promise<string | null> {
  if (!file.type.startsWith("image/")) return null;
  const srcUrl = await new Promise<string>((resolve) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result ?? ""));
    reader.onerror = () => resolve("");
    reader.readAsDataURL(file);
  });
  if (!srcUrl) return null;
  const img = await new Promise<HTMLImageElement | null>((resolve) => {
    const el = new Image();
    el.onload = () => resolve(el);
    el.onerror = () => resolve(null);
    el.src = srcUrl;
  });
  if (!img || !img.width || !img.height) return null;
  const scale = Math.min(1, maxDim / Math.max(img.width, img.height));
  const w = Math.max(1, Math.round(img.width * scale));
  const h = Math.max(1, Math.round(img.height * scale));
  const canvas = document.createElement("canvas");
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext("2d");
  if (!ctx) return null;
  ctx.drawImage(img, 0, 0, w, h);
  const png = canvas.toDataURL("image/png");
  if (png.length <= maxChars) return png;
  for (const quality of [0.9, 0.8, 0.68, 0.54]) {
    const jpeg = canvas.toDataURL("image/jpeg", quality);
    if (jpeg.length <= maxChars) return jpeg;
  }
  const final = canvas.toDataURL("image/jpeg", 0.45);
  return final.length <= maxChars ? final : null;
}
