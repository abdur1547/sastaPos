import { Injectable, inject } from "@angular/core";
import { SqliteRecord } from "@powersync/common";

import { DatabaseService } from "../database/database.service";
import {
  AuthenticatedUser,
  LocalCredential,
  PasswordHashOutput,
  UserRole,
  UserStatus,
} from "./auth.model";

interface LocalCredentialRow extends SqliteRecord {
  readonly id: string;
  readonly email: string;
  readonly salt: string;
  readonly password_hash: string;
  readonly algorithm: string;
  readonly user_id: string;
  readonly name: string;
  readonly role: string;
  readonly status: string;
  readonly store_id: string | null;
  readonly last_authenticated_at: string;
}

@Injectable({ providedIn: "root" })
export class LocalAuthRepository {
  private readonly database = inject(DatabaseService);

  async saveCredential(
    user: AuthenticatedUser,
    hashOutput: PasswordHashOutput,
  ): Promise<void> {
    const now = new Date().toISOString();
    await this.database.execute(
      `INSERT OR REPLACE INTO local_auth_credentials (
        id, email, salt, password_hash, algorithm, user_id, name, role, status, store_id, last_authenticated_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      [
        user.id,
        user.email.toLowerCase(),
        hashOutput.salt,
        hashOutput.hash,
        hashOutput.algorithm,
        user.id,
        user.name,
        user.role,
        user.status,
        user.storeId,
        now,
      ],
    );
  }

  async findByEmail(email: string): Promise<LocalCredential | null> {
    const row = await this.database.getOptional<LocalCredentialRow>(
      `SELECT * FROM local_auth_credentials WHERE lower(email) = lower(?)`,
      [email.trim()],
    );
    if (!row) {
      return null;
    }
    return {
      id: row.id,
      email: row.email,
      salt: row.salt,
      passwordHash: row.password_hash,
      algorithm: row.algorithm,
      userId: row.user_id,
      name: row.name,
      role: row.role as UserRole,
      status: row.status as UserStatus,
      storeId: row.store_id,
      lastAuthenticatedAt: row.last_authenticated_at,
    };
  }

  async updateLastAuthenticated(email: string): Promise<void> {
    const now = new Date().toISOString();
    await this.database.execute(
      `UPDATE local_auth_credentials SET last_authenticated_at = ? WHERE lower(email) = lower(?)`,
      [now, email.trim()],
    );
  }

  async count(): Promise<number> {
    const row = await this.database.getOptional<{ count: number }>(
      `SELECT count(*) as count FROM local_auth_credentials`,
    );
    return row?.count ?? 0;
  }
}
