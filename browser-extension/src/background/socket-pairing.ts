import type { PairingInfo, PhoneSocketMessage } from '../shared/types';
import * as storage from './storage';

/** Apply a socket frame only to the pairing that authenticated that socket. */
export async function handleSocketPairingMessage(
  msg: PhoneSocketMessage,
  pairing: PairingInfo,
  onInvalidated: () => void,
  onUpdated: () => void = () => {},
): Promise<boolean> {
  if ((msg.type === 'ip_changed' && msg.newIp) || (msg.type === 'token_refresh' && msg.next_token)) {
    return !!await storage.withCurrentPairing(pairing, async (current, actions) => {
      const updated = msg.type === 'ip_changed'
        ? { ...current, phoneIp: msg.newIp! }
        : { ...current, authToken: msg.next_token! };
      await actions.save(updated);
      onUpdated();
      return true;
    });
  }
  if (msg.type === 'pairing_invalidated') {
    return !!await storage.withCurrentPairing(pairing, async (_current, actions) => {
      await actions.remove();
      await storage.clearConnectionHistory();
      onInvalidated();
      return true;
    });
  }
  return false;
}
