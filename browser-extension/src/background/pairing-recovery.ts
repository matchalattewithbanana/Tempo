import type { PairingInfo } from '../shared/types';
import * as storage from './storage';

export async function updateRecoveredAddress(generation: string, authToken: string, phoneIp: string): Promise<PairingInfo | null> {
  const current = await storage.getPairing();
  if (!current || current.generation !== generation || current.authToken !== authToken) return null;
  return storage.updatePairingIfCurrent(current, { phoneIp });
}
