import { setupZonelessTestEnv } from 'jest-preset-angular/setup-env/zoneless';

setupZonelessTestEnv();

jest.mock(
  '@powersync/tauri-plugin',
  () => ({
    PowerSyncTauriDatabase: jest.fn().mockImplementation(() => ({
      init: jest.fn(),
      rustHandle: 1,
      writeTransaction: jest.fn(),
      registerListener: jest.fn(),
      execute: jest.fn(),
      getAll: jest.fn(),
      getOptional: jest.fn(),
      get: jest.fn(),
    })),
  }),
  { virtual: true }
);
