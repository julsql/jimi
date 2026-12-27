import AsyncStorage from '@react-native-async-storage/async-storage';
import * as Crypto from 'expo-crypto';
import { CLIENT_KEY_HEADER, createClientKey } from './installAuth';

const clientKey = createClientKey(AsyncStorage, () => Crypto.getRandomBytes(32));

// Required by every endpoint that reads or changes a user's data.
export async function authHeaders(): Promise<Record<string, string>> {
  return { [CLIENT_KEY_HEADER]: await clientKey() };
}
