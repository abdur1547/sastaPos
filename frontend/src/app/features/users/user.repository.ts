import { Injectable, inject } from "@angular/core";
import { Observable, firstValueFrom, map } from "rxjs";

import { DatabaseService } from "../../core/database/database.service";
import { OnlineService } from "../../core/network/online.service";
import { ApiError } from "../../core/http/api-error.model";
import { BaseApiService } from "../../core/http/base-api.service";
import type { UserRecord } from "../../core/powersync/app-schema";
import { CreateUserInput, UpdateUserInput } from "./user-input.model";
import {
  UserConflictError,
  UserNotFoundError,
  UserPersistenceError,
} from "./user.errors";
import { User, UserRole, UserStatus } from "./user.model";

/** Mirrors the backend `UserDTO`. */
interface UserResponse {
  readonly id: string;
  readonly name: string;
  readonly email: string;
  readonly role: UserRole;
  readonly status: UserStatus;
  readonly lastLoginAt: string | null;
  readonly store: string | null;
}

/** HTTP access with offline SQLite fallback for staff listing. */
@Injectable({ providedIn: "root" })
export class UserRepository extends BaseApiService {
  private readonly database = inject(DatabaseService);
  private readonly online = inject(OnlineService);

  async list(): Promise<readonly User[]> {
    if (this.online.online()) {
      try {
        return await this.run(
          this.get<UserResponse[]>("/api/users").pipe(
            map((rows) => rows.map(toUser)),
          ),
        );
      } catch (error) {
        console.warn("[Users] online fetch failed, falling back to local DB", error);
      }
    }

    const rows = await this.database.getAll<UserRecord>(
      "SELECT * FROM users ORDER BY name ASC",
    );
    return rows.map(fromLocalUserRecord);
  }

  async findById(id: string): Promise<User | null> {
    if (this.online.online()) {
      try {
        return await this.run(
          this.get<UserResponse>(`/api/users/${id}`).pipe(map(toUser)),
          id,
        );
      } catch (error) {
        if (error instanceof UserNotFoundError) {
          return null;
        }
        console.warn("[Users] online findById failed, falling back to local DB", error);
      }
    }

    const row = await this.database.getOptional<UserRecord>(
      "SELECT * FROM users WHERE id = ?",
      [id],
    );
    return row ? fromLocalUserRecord(row) : null;
  }

  create(input: CreateUserInput): Promise<string> {
    return this.run(this.post<string, CreateUserInput>("/api/users", input));
  }

  async update(id: string, input: UpdateUserInput): Promise<void> {
    await this.run(
      this.put<string, UpdateUserInput>(`/api/users/${id}`, input),
      id,
    );
  }

  async remove(id: string): Promise<void> {
    await this.run(this.delete<void>(`/api/users/${id}`), id);
  }

  private async run<T>(request: Observable<T>, id = ""): Promise<T> {
    try {
      return await firstValueFrom(request);
    } catch (error) {
      throw translate(error, id);
    }
  }
}

function toUser(row: UserResponse): User {
  return {
    id: row.id,
    name: row.name,
    email: row.email,
    role: row.role,
    status: row.status,
    lastLoginAt: row.lastLoginAt,
    storeId: row.store,
  };
}

function fromLocalUserRecord(row: UserRecord): User {
  return {
    id: row.id,
    name: row.name ?? "",
    email: row.email ?? "",
    role: (row.role as UserRole) ?? "CASHIER",
    status: (row.status as UserStatus) ?? "ACTIVE",
    lastLoginAt: row.last_login_at,
    storeId: row.store_id,
  };
}

function translate(error: unknown, id: string): Error {
  if (!(error instanceof ApiError)) {
    return new UserPersistenceError("Something went wrong. Please try again.");
  }
  if (error.status === 404) {
    return new UserNotFoundError(id);
  }
  if (error.status === 409) {
    return new UserConflictError(error.message);
  }
  return error;
}
