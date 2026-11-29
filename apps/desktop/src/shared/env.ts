export function readEnv(
  primary: string,
  legacy: string,
  env: NodeJS.ProcessEnv = process.env,
): string | undefined {
  const value = env[primary]?.trim();
  if (value) return value;
  const legacyValue = env[legacy]?.trim();
  return legacyValue ? legacyValue : undefined;
}
