export type InitialAdminSeedDecision =
  | { action: 'preserve-existing' }
  | { action: 'create'; password: string };

/**
 * Seed may create the first Admin only when no Admin identity already exists.
 * It never resets a password, changes a role, renames another Admin, or creates
 * a separate alias/Co-Admin row.
 */
export function decideInitialAdminSeed(
  configuredAdminExists: boolean,
  anotherAdminExists: boolean,
  configuredPassword: string | undefined
): InitialAdminSeedDecision {
  if (configuredAdminExists) return { action: 'preserve-existing' };
  if (anotherAdminExists) {
    throw new Error(
      'A different Admin identity already exists. Seed will not create, rename, reset, or promote an Admin; resolve the configured owner identity through an explicitly reviewed Admin operation.'
    );
  }

  const password = configuredPassword?.trim();
  if (!password || password.length < 20) {
    throw new Error(
      'Initial Admin creation requires an explicitly configured ADMIN_INITIAL_PASSWORD of at least 20 characters. No default password is provided.'
    );
  }
  return { action: 'create', password };
}
