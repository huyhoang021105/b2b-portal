#!/usr/bin/env python3
"""
identity_generator.py — mock reference data (drivers, users, memberships, roles, logins) + ground truth (J1)

Same two-halves idea as fleet_generator.py:
  1. build_reference() : invents source rows and writes them to seed_reference.sql (becomes a Flyway seed)
  2. ground_truth()    : reads ONLY those rows (+ the fleet vehicle snapshots) and applies the rules of
                         decision 008 "Đáp án identity" -> org/user snapshot x 30 days + 3 driver rollup columns

Reuses tenants 1-7 and organizations 11/12 seeded by V13. Driver ids 5001..5400 match driver_id in the
vehicle.state.changed events of fleet_generator.py (same --seed).
Every timestamp is +07:00; "effective at D" means still effective at (D+1) 00:00 +07:00.
"""
import argparse, json, random
from datetime import datetime, timedelta
from uuid import NAMESPACE_DNS, uuid5

import fleet_generator as fleet
from fleet_generator import START_DATE, TENANTS, REGIONS, ORG_OF, VN_TZ, children, is_under, branch_path_of, day_start

NS_ID = uuid5(NAMESPACE_DNS, "b2b-portal.j1.identity")
TENANT_ID = {path: i + 1 for i, (path, _, _) in enumerate(TENANTS)}       # same ids as V13
PARENT = {path: (path.rsplit(".", 1)[0] if "." in path else None) for path, _, _ in TENANTS}
N_DRIVERS, DRIVER_ID_BASE = 400, fleet.DRIVER_ID_BASE                      # 5001..5400
USER_ID_BASE, MEMBERSHIP_ID_BASE, ROLE_ASSIGNMENT_ID_BASE, AUDIT_ID_BASE = 7000, 8000, 9000, 900_000

# (id, slug, display_name, tax_code, industry, is_b2b, active, created_day). 11/12 exist from V13 and are
# only patched (created_at etc.); 13 is new: created mid-period, inactive, not B2B, no tenant yet.
ORGS = [
    (11, "xanh-ha-noi", "DNVT Xanh Ha Noi", "0109000011", "Van tai hanh khach", True, True, -400),
    (12, "gsm-sai-gon", "DNVT GSM Sai Gon", "0309000012", "Van tai hanh khach", True, True, -300),
    (13, "mai-linh-da-nang", "DNVT Mai Linh Da Nang", None, "Van tai hanh khach", False, False, 12),
]
V13_ORG_IDS = (11, 12)
# role_code -> (tier, biz_type_id, scope_mode). Codes sort the same under COLLATE "C" and en_US.
ROLES = {
    "FLEET_MANAGER": ("BIZ_TYPE", "FLEET", "SELF_AND_CHILDREN"),
    "FLEET_VIEWER": ("BIZ_TYPE", "FLEET", "SELF_ONLY"),
    "HQ_ADMIN": ("SYSTEM", None, "GLOBAL"),
    "ORG_ADMIN": ("BIZ_TYPE", "FLEET", "SELF_AND_CHILDREN"),
    "REPORT_VIEWER": ("BIZ_TYPE", "FLEET", "SELF_ONLY"),
}
BIZ_ROLES = [r for r, (tier, _, _) in ROLES.items() if tier == "BIZ_TYPE"]
SCOPE_WIDTH = {"SELF_ONLY": 1, "SELF_AND_CHILDREN": 2, "GLOBAL": 3}
FAMILY = ["Nguyen", "Tran", "Le", "Pham", "Hoang", "Phan", "Vu", "Dang", "Bui", "Do"]
MIDDLE = ["Van", "Thi", "Minh", "Duc", "Ngoc", "Thanh", "Quoc", "Huu"]
GIVEN = ["An", "Binh", "Cuong", "Dung", "Giang", "Hai", "Hung", "Khoa", "Lan", "Long",
         "Mai", "Nam", "Phuong", "Quan", "Son", "Tam", "Thao", "Trang", "Tuan", "Viet"]
DOMAINS = ["xanhsm.vn", "gsm.vn", "gmail.com", "outlook.com", "yahoo.com.vn"]


def day_end(d):
    return day_start(d + 1)


def day_index(t):
    return (t.astimezone(VN_TZ).date() - START_DATE).days


def effective(start, until, d):
    """Effective at the end of day d: start < (d+1) 00:00 and not ended before it (NULL = open)."""
    end = day_end(d)
    return (start is None or start < end) and (until is None or until >= end)


# ------------------------------------------------------------------------- reference data
class Builder:
    def __init__(self, seed, days, vehicle_snapshots):
        self.rng = random.Random(seed)
        self.seed, self.days, self.snapshots = seed, days, vehicle_snapshots

    def at(self, d):
        return day_start(d) + timedelta(seconds=self.rng.randrange(60, 86_340))

    def name(self):
        return self.rng.choice(FAMILY), self.rng.choice(MIDDLE), self.rng.choice(GIVEN)

    def drivers(self, n_late_start, n_ended):
        rng, days = self.rng, self.days
        assigned = {}                                      # driver_id -> sorted days with a vehicle
        home = {}                                          # driver_id -> tenant path of the first vehicle
        for d, snap in enumerate(self.snapshots):
            for vid in sorted(snap):
                did = snap[vid]["driver_id"]
                if did is None:
                    continue
                assigned.setdefault(did, []).append(d)
                home.setdefault(did, snap[vid]["tenant_path"])
        ids = [DRIVER_ID_BASE + i for i in range(1, N_DRIVERS + 1)]
        # Windows are cut around the days a driver really drives, so no vehicle points at a driver
        # who is not effective that day.
        late = rng.sample([i for i in ids if i not in assigned or assigned[i][0] >= 3], n_late_start)
        ended = rng.sample([i for i in ids if i not in late and (i not in assigned or assigned[i][-1] <= days - 4)],
                           n_ended)
        rows = []
        for did in ids:
            if did in home:
                region = ".".join(home[did].split(".")[:2])
                branch = branch_path_of(home[did])
                status = "ACTIVE" if rng.random() < 0.95 else "SUSPENDED"
            else:
                region = rng.choice(REGIONS)
                branch = rng.choice(children(region) + [None])
                status = rng.choices(["ACTIVE", "INACTIVE", "SUSPENDED", "PENDING"], [0.6, 0.15, 0.1, 0.15])[0]
            start = self.at(rng.randint(-240, -10))
            until = None
            if did in late:
                start = self.at(rng.randint(1, assigned[did][0] if did in assigned else days - 2))
            if did in ended:
                until = self.at(rng.randint(assigned[did][-1] + 1 if did in assigned else 2, days - 2))
                status = "TERMINATED"
            family, middle, given = self.name()
            rows.append({
                "id": did, "country_code": "vn", "owning_tenant_id": TENANT_ID[region], "owning_tenant_path": region,
                "organization_id": ORG_OF[region], "full_name": f"{family} {middle} {given}",
                "active": status == "ACTIVE", "status": status, "branch_path": branch,
                "effective_from": start, "effective_until": until, "created_at": start, "updated_at": start,
            })
        return rows

    def users(self, n_users):
        rng, days = self.rng, self.days
        ids = [USER_ID_BASE + i for i in range(1, n_users + 1)]
        pool = rng.sample(ids, len(ids))                   # disjoint scenario groups, taken in order

        def take(k):
            group, pool[:] = pool[:k], pool[k:]
            return set(group)

        hq, no_membership = take(3), take(2)
        created_mid, never_login, first_login_mid = take(10), take(12), take(10)
        movers, membership_expired, suspended = take(4), take(3), take(3)
        no_at, no_email, upper_domain = take(2), take(3), take(5)
        inactive = set(rng.sample(ids, 8))
        cross_org_mover = min(movers)

        accounts, memberships, logins = [], [], {}
        for uid in ids:
            family, middle, given = self.name()
            username = f"{given}{family[0]}{middle[0]}{uid}".lower()
            # created_mid users are never movers/expired (disjoint groups), so their late creation day
            # always leaves room for the other windows below.
            created_day = rng.randint(1, days - 3) if uid in created_mid else rng.randint(-400, -30)
            created = self.at(created_day)
            domain = rng.choice(DOMAINS)
            email = f"{username}@{domain.upper() if uid in upper_domain else domain}"
            if uid in no_at:
                email = f"{username}.{domain}"             # bad source data: no '@' -> email_domain NULL
            if uid in no_email:
                email = None
            phone = f"+849{uid:08d}" if email is None or rng.random() < 0.5 else None

            if uid in never_login:
                first_login_day = None
            elif uid in first_login_mid or uid in created_mid:
                first_login_day = rng.randint(max(created_day, 0) + 1, days - 1)
            else:
                first_login_day = rng.randint(created_day + 1, -1)
            logins[uid] = self.login_times(created, first_login_day)
            accounts.append({
                "id": uid, "country_code": "vn", "keycloak_sub": str(uuid5(NS_ID, f"user-s{self.seed}-{uid}")),
                "username": username, "email": email, "phone": phone,
                "display_name": f"{family} {middle} {given}", "first_name": given, "last_name": f"{family} {middle}",
                "active": uid not in inactive, "created_at": created, "updated_at": created,
                "first_login_at": min(logins[uid]["LOGIN"]) if logins[uid]["LOGIN"] else None,
            })
            if uid in no_membership:
                continue
            tenant = "vn" if uid in hq else rng.choice([p for p, _, _ in TENANTS if p != "vn"])
            m = {"user_account_id": uid, "tenant": tenant, "status": "ACTIVE", "from": created, "until": None}
            if uid in suspended:
                m["status"] = "SUSPENDED"
            if uid in membership_expired:
                m |= {"status": "EXPIRED", "until": self.at(rng.randint(2, days - 3))}
            memberships.append(m)
            if uid in movers:                               # primary tenant changes mid-period
                moved = self.at(rng.randint(5, days - 5))
                other_region = [r for r in REGIONS if not is_under(tenant, r)][0]
                target = rng.choice([p for p, _, _ in TENANTS if p not in ("vn", tenant)
                                     and (uid != cross_org_mover or is_under(p, other_region))])
                m |= {"status": "EXPIRED", "until": moved}
                memberships.append({"user_account_id": uid, "tenant": target, "status": "ACTIVE",
                                    "from": moved, "until": None})
        membership_rows = [{
            "id": MEMBERSHIP_ID_BASE + i, "country_code": "vn", "user_account_id": m["user_account_id"],
            "primary_tenant_id": TENANT_ID[m["tenant"]], "is_primary": True, "status": m["status"],
            "active_from": m["from"], "active_until": m["until"], "created_at": m["from"],
        } for i, m in enumerate(memberships, start=1)]
        return accounts, membership_rows, logins, hq

    def login_times(self, created, first_login_day):
        """LOGIN times from the first login on (incl. the 6 days before the period, for the 7-day window
        of day 0), plus LOGIN_FAILED noise that must never count as a login. Nothing before `created`."""
        rng, out = self.rng, {"LOGIN": [], "LOGIN_FAILED": []}
        if rng.random() < 0.3:
            failed_day = rng.randint(max(day_index(created), -6), self.days - 1)
            out["LOGIN_FAILED"].append(max(self.at(failed_day), created + timedelta(minutes=1)))
        if first_login_day is None:
            return out
        first = max(self.at(first_login_day), created + timedelta(minutes=5))
        out["LOGIN"].append(first)
        p_daily = rng.choice([0.05, 0.2, 0.5, 0.9])
        for d in range(max(first_login_day, -6), self.days):
            if rng.random() < p_daily:
                t = self.at(d)
                if t > first:
                    out["LOGIN"].append(t)
        return out

    def role_assignments(self, accounts, memberships, hq):
        rng, days = self.rng, self.days
        first_membership = {}
        for m in memberships:
            first_membership.setdefault(m["user_account_id"], m)
        created = {a["id"]: a["created_at"] for a in accounts}
        path_of = {i: p for p, i in TENANT_ID.items()}
        rows = []
        for uid in sorted(first_membership):
            m = first_membership[uid]
            codes = ["HQ_ADMIN"] if uid in hq else sorted(rng.sample(BIZ_ROLES, rng.choice([1, 1, 2])))
            for code in codes:
                start, until, revoked = created[uid], None, None
                created_day = day_index(created[uid])
                roll = rng.random()
                if roll < 0.10 and created_day < days - 4:          # granted mid-period
                    start = self.at(rng.randint(max(created_day, 0) + 1, days - 3))
                elif roll < 0.18:                                   # expires mid-period
                    until = self.at(rng.randint(max(created_day, 0) + 1, days - 2))
                elif roll < 0.24:                                   # revoked mid-period
                    revoked = self.at(rng.randint(max(created_day, 0) + 1, days - 2))
                rows.append({
                    "id": ROLE_ASSIGNMENT_ID_BASE + len(rows) + 1, "country_code": "vn", "user_account_id": uid,
                    "role_code": code, "scope_node": path_of[m["primary_tenant_id"]],
                    "scope_tenant_id": m["primary_tenant_id"], "scope_mode": ROLES[code][2],
                    "active": revoked is None, "effective_from": start, "effective_until": until,
                    "revoked_at": revoked,
                })
        return rows


def audit_rows(logins, memberships):
    raw = []
    for uid in sorted(logins):
        for action in ("LOGIN", "LOGIN_FAILED"):
            for t in logins[uid][action]:
                m = primary_membership(memberships, uid, t)
                raw.append((t, uid, action, m["primary_tenant_id"] if m else None))
    raw.sort(key=lambda r: (r[0], r[1], r[2]))
    return [{"id": AUDIT_ID_BASE + i, "country_code": "vn", "tenant_id": tenant, "actor_user_id": uid,
             "action": action, "resource_type": "SESSION", "created_at": t}
            for i, (t, uid, action, tenant) in enumerate(raw, start=1)]


def primary_membership(memberships, uid, instant):
    """Primary membership of uid in effect at `instant` (latest active_from, then highest id)."""
    live = [m for m in memberships if m["user_account_id"] == uid and m["is_primary"]
            and (m["active_from"] is None or m["active_from"] < instant)
            and (m["active_until"] is None or m["active_until"] >= instant)]
    return max(live, key=lambda m: (m["active_from"] or datetime.min.replace(tzinfo=VN_TZ), m["id"]), default=None)


def build_reference(args, vehicle_snapshots):
    b = Builder(args.seed, args.days, vehicle_snapshots)
    drivers = b.drivers(args.late_start_drivers, args.ended_drivers)
    accounts, memberships, logins, hq = b.users(args.users)
    roles = b.role_assignments(accounts, memberships, hq)
    orgs = [{"id": i, "country_code": "vn", "slug": slug, "display_name": name, "tax_code": tax,
             "industry": industry, "is_b2b": b2b, "active": active, "created_at": day_start(created_day)}
            for i, slug, name, tax, industry, b2b, active, created_day in ORGS]
    return {"organization": orgs, "app_role": [
                {"role_code": code, "name": code.replace("_", " ").title(), "description": f"Mock role {code}",
                 "tier": tier, "biz_type_id": biz} for code, (tier, biz, _) in ROLES.items()],
            "user_account": accounts, "user_membership": memberships, "user_role_assignment": roles,
            "driver": drivers, "audit_log": audit_rows(logins, memberships)}


# --------------------------------------------------------------------------- ground truth
def ground_truth(ref, vehicle_snapshots, days):
    """Decision 008 "Đáp án identity", computed from the exported rows alone."""
    tenant_path = {i: p for p, i in TENANT_ID.items()}
    logins = {}
    for a in ref["audit_log"]:
        if a["action"] == "LOGIN":
            logins.setdefault(a["actor_user_id"], []).append(a["created_at"])

    users, orgs, drivers_rollup = [], [], []
    prev_orgs = None
    for d in range(days):
        day = START_DATE + timedelta(days=d)
        end, week_start = day_end(d), day_start(d - 6)
        # ---- users
        day_users = []
        for a in ref["user_account"]:
            if a["created_at"] >= end:
                continue
            uid = a["id"]
            m = primary_membership(ref["user_membership"], uid, end)
            path = tenant_path[m["primary_tenant_id"]] if m else None
            live_roles = [r for r in ref["user_role_assignment"] if r["user_account_id"] == uid
                          and r["effective_from"] < end
                          and (r["effective_until"] is None or r["effective_until"] >= end)
                          and (r["revoked_at"] is None or r["revoked_at"] >= end)]
            seen = [t for t in logins.get(uid, []) if t < end]
            last = max(seen, default=None)
            email = a["email"]
            day_users.append({
                "snapshot_date": day.isoformat(), "user_account_id": uid,
                "organization_id": ORG_OF[path] if path else None, "tenant_path": path,
                "email_domain": email.split("@", 1)[1].lower() if email and "@" in email else None,
                "display_name": a["display_name"], "account_active": a["active"],
                "role_codes": sorted({r["role_code"] for r in live_roles}),
                "first_login_at": iso(a["first_login_at"]) if a["first_login_at"] and a["first_login_at"] < end else None,
                "last_login_at": iso(last),
                "days_since_login": (day - last.astimezone(VN_TZ).date()).days if last else None,
                "scope_mode": max((r["scope_mode"] for r in live_roles), key=SCOPE_WIDTH.get, default=None),
                "membership_status": m["status"] if m else None,
                "_logged_in_7d": any(week_start <= t < end for t in seen),
            })
        # ---- drivers (decision 008 D6)
        live_drivers = [r for r in ref["driver"] if effective(r["effective_from"], r["effective_until"], d)]
        driving = {v["driver_id"] for v in vehicle_snapshots[d].values() if v["driver_id"] is not None}
        for scope, _, _ in TENANTS:
            inside = [r for r in live_drivers if is_under(r["branch_path"] or r["owning_tenant_path"], scope)]
            drivers_rollup.append({
                "snapshot_date": day.isoformat(), "scope_path": scope, "total_drivers": len(inside),
                "drivers_active": sum(r["status"] == "ACTIVE" for r in inside),
                "drivers_unassigned": sum(r["id"] not in driving for r in inside),
            })
        # ---- organizations
        day_orgs = set()
        for o in ref["organization"]:
            if o["created_at"] >= end:
                continue
            day_orgs.add(o["id"])
            own = [p for p, _, org in TENANTS if org == o["id"]]
            roots = [p for p in own if PARENT[p] not in own]
            root = roots[0] if len(roots) == 1 else None
            members = [u for u in day_users if u["organization_id"] == o["id"]]
            orgs.append({
                "snapshot_date": day.isoformat(), "organization_id": o["id"], "country_code": o["country_code"],
                "display_name": o["display_name"], "tax_code": o["tax_code"], "industry": o["industry"],
                "is_b2b": o["is_b2b"], "org_active": o["active"], "root_tenant_path": root,
                "tenant_count": len(own),
                "branch_count": sum(t == "BRANCH" for p, t, org in TENANTS if org == o["id"]),
                "vehicle_count": sum(is_under(v["tenant_path"], root) for v in vehicle_snapshots[d].values())
                if root else 0,
                "driver_count": sum(r["organization_id"] == o["id"] for r in live_drivers),
                "user_count": len(members),
                "active_user_count": sum(u["account_active"] for u in members),
                "never_logged_in_count": sum(u["first_login_at"] is None for u in members),
                "logged_in_7d_count": sum(u["_logged_in_7d"] for u in members),
                "is_new": prev_orgs is not None and o["id"] not in prev_orgs,
            })
        prev_orgs = day_orgs
        users += day_users
    for u in users:
        del u["_logged_in_7d"]
    return orgs, users, drivers_rollup


def iso(t):
    return t.astimezone(VN_TZ).isoformat() if t else None


def scenario_summary(ref, orgs, users, drivers_rollup):
    """Proof, read back from the answer rows, that every case really happens. Empty list = generator bug."""
    by_user = {}
    for u in users:
        by_user.setdefault(u["user_account_id"], []).append(u)
    s = {k: [] for k in ("user_created_mid_period", "first_login_mid_period", "never_logged_in", "tenant_changed",
                         "org_changed", "membership_ended", "role_added", "role_removed", "email_domain_null",
                         "email_domain_lowercased", "login_failed_only_users", "org_is_new", "org_root_null",
                         "driver_became_effective", "driver_stopped_being_effective")}
    first_day = START_DATE.isoformat()
    for uid, rows in sorted(by_user.items()):
        if rows[0]["snapshot_date"] != first_day:
            s["user_created_mid_period"].append([uid, rows[0]["snapshot_date"]])
        if rows[-1]["first_login_at"] is None:
            s["never_logged_in"].append(uid)
        if rows[0]["email_domain"] is None:
            s["email_domain_null"].append(uid)
        for prev, cur in zip(rows, rows[1:]):
            day = cur["snapshot_date"]
            if prev["first_login_at"] is None and cur["first_login_at"] is not None:
                s["first_login_mid_period"].append([uid, day])
            if prev["tenant_path"] and cur["tenant_path"] and prev["tenant_path"] != cur["tenant_path"]:
                s["tenant_changed"].append([uid, day, prev["tenant_path"], cur["tenant_path"]])
            if prev["organization_id"] and cur["organization_id"] and prev["organization_id"] != cur["organization_id"]:
                s["org_changed"].append([uid, day, prev["organization_id"], cur["organization_id"]])
            if prev["tenant_path"] and not cur["tenant_path"]:
                s["membership_ended"].append([uid, day])
            s["role_added"] += [[uid, day, r] for r in sorted(set(cur["role_codes"]) - set(prev["role_codes"]))]
            s["role_removed"] += [[uid, day, r] for r in sorted(set(prev["role_codes"]) - set(cur["role_codes"]))]
    for a in ref["user_account"]:
        if a["email"] and "@" in a["email"] and a["email"].split("@", 1)[1] != a["email"].split("@", 1)[1].lower():
            s["email_domain_lowercased"].append(a["id"])
    login_users = {a["actor_user_id"] for a in ref["audit_log"] if a["action"] == "LOGIN"}
    s["login_failed_only_users"] = sorted({a["actor_user_id"] for a in ref["audit_log"]
                                           if a["action"] == "LOGIN_FAILED"} - login_users)
    seen_orgs = {}
    for o in orgs:
        seen_orgs.setdefault(o["organization_id"], o)
        if o["is_new"]:
            s["org_is_new"].append([o["organization_id"], o["snapshot_date"]])
    s["org_root_null"] = sorted(i for i, o in seen_orgs.items() if o["root_tenant_path"] is None)
    for r in ref["driver"]:
        if day_index(r["effective_from"]) >= 1:
            s["driver_became_effective"].append([r["id"], iso(r["effective_from"])[:10]])
        if r["effective_until"] is not None:
            s["driver_stopped_being_effective"].append([r["id"], iso(r["effective_until"])[:10]])
    s["membership_status_values"] = sorted({u["membership_status"] for u in users if u["membership_status"]})
    s["scope_mode_values"] = sorted({u["scope_mode"] for u in users if u["scope_mode"]})
    s["drivers_unassigned_max_at_root"] = max(r["drivers_unassigned"] for r in drivers_rollup if r["scope_path"] == "vn")
    missing = sorted(k for k, v in s.items() if v in ([], 0))
    if missing:
        raise SystemExit(f"[!] scenarios never happened: {missing} — change the seed or the scenario sizes")
    return s


# ------------------------------------------------------------------------------ output
SQL_COLUMNS = [   # (table, source key, columns, conflict target)
    ("identity.organization", "organization",
     ["id", "country_code", "slug", "display_name", "tax_code", "industry", "is_b2b", "active", "created_at"], "id"),
    ("authz.app_role", "app_role", ["role_code", "name", "description", "tier", "biz_type_id"], "role_code"),
    ("identity.user_account", "user_account",
     ["id", "country_code", "keycloak_sub", "username", "email", "phone", "display_name", "first_name", "last_name",
      "active", "created_at", "updated_at", "first_login_at"], "id"),
    ("identity.user_membership", "user_membership",
     ["id", "country_code", "user_account_id", "primary_tenant_id", "is_primary", "status", "active_from",
      "active_until", "created_at"], "id"),
    ("authz.user_role_assignment", "user_role_assignment",
     ["id", "country_code", "user_account_id", "role_code", "scope_node", "scope_tenant_id", "scope_mode", "active",
      "effective_from", "effective_until", "revoked_at"], "id"),
    ("biz.driver", "driver",
     ["id", "country_code", "owning_tenant_id", "owning_tenant_path", "organization_id", "full_name", "active",
      "status", "branch_path", "effective_from", "effective_until", "created_at", "updated_at"], "id"),
    ("ops.audit_log", "audit_log",
     ["id", "country_code", "tenant_id", "actor_user_id", "action", "resource_type", "created_at"], "id"),
]
ROWS_PER_INSERT = 200


def sql_literal(v):
    if v is None:
        return "NULL"
    if isinstance(v, bool):
        return "TRUE" if v else "FALSE"
    if isinstance(v, int):
        return str(v)
    if isinstance(v, datetime):
        return f"'{iso(v)}'"
    return "'" + str(v).replace("'", "''") + "'"


def write_sql(path, ref, seed):
    with open(path, "w") as f:
        f.write(f"-- Mock reference data for J1 week 3 (decision 008 D2). GENERATED, do not edit by hand:\n"
                f"--   python3 client-generator/identity_generator.py --seed {seed}\n"
                f"-- Answer computed from exactly these rows: client-generator/ground_truth_identity.json\n"
                f"-- Idempotent: every INSERT is ON CONFLICT DO NOTHING; the UPDATEs only set fixed values.\n\n")
        f.write("-- Organizations 11/12 come from V13 with created_at = migration time; give them a creation\n"
                "-- date before the reporting window so they exist on every snapshot day.\n")
        for o in ref["organization"]:
            if o["id"] in V13_ORG_IDS:
                f.write(f"UPDATE identity.organization SET created_at = {sql_literal(o['created_at'])}, "
                        f"tax_code = {sql_literal(o['tax_code'])}, industry = {sql_literal(o['industry'])}, "
                        f"is_b2b = {sql_literal(o['is_b2b'])} WHERE id = {o['id']};\n")
        for table, key, cols, conflict in SQL_COLUMNS:
            rows = [r for r in ref[key] if not (key == "organization" and r["id"] in V13_ORG_IDS)]
            f.write(f"\n-- {table}: {len(rows)} rows\n")
            for i in range(0, len(rows), ROWS_PER_INSERT):
                chunk = rows[i:i + ROWS_PER_INSERT]
                f.write(f"INSERT INTO {table} ({', '.join(cols)}) VALUES\n")
                f.write(",\n".join("    (" + ", ".join(sql_literal(r[c]) for c in cols) + ")" for r in chunk))
                f.write(f"\nON CONFLICT ({conflict}) DO NOTHING;\n")


def write_ground_truth(path, meta, scenarios, drivers_rollup, orgs, users):
    # One row per line: readable in a diff, still valid JSON.
    with open(path, "w") as f:
        f.write('{\n"metadata": ' + json.dumps(meta, sort_keys=True) + ',\n')
        f.write('"scenarios": ' + json.dumps(scenarios, sort_keys=True) + ',\n')
        sections = [("fleet_daily_rollup_drivers", drivers_rollup), ("org_daily_snapshot", orgs),
                    ("user_daily_snapshot", users)]
        f.write(",\n".join(f'"{name}": [\n' + ",\n".join(json.dumps(r, sort_keys=True) for r in rows) + "\n]"
                           for name, rows in sections))
        f.write("\n}\n")


def build_parser():
    p = argparse.ArgumentParser(description="J1 mock identity/driver reference data + ground truth")
    p.add_argument("--seed", type=int, default=42, help="must equal fleet_generator.py --seed")
    p.add_argument("--days", type=int, default=30)
    p.add_argument("--users", type=int, default=90)
    p.add_argument("--late-start-drivers", type=int, default=15, help="drivers effective only from mid-period")
    p.add_argument("--ended-drivers", type=int, default=12, help="drivers TERMINATED mid-period")
    p.add_argument("--output", default="client-generator/ground_truth_identity.json")
    p.add_argument("--sql-out", default="client-generator/seed_reference.sql")
    return p


def main():
    args = build_parser().parse_args()
    fleet_args = fleet.build_parser().parse_args(["--seed", str(args.seed), "--days", str(args.days)])
    vehicle_snapshots, _ = fleet.ground_truth(fleet.generate_events(fleet_args), args.days)
    ref = build_reference(args, vehicle_snapshots)
    orgs, users, drivers_rollup = ground_truth(ref, vehicle_snapshots, args.days)
    scenarios = scenario_summary(ref, orgs, users, drivers_rollup)     # fails before writing anything
    meta = {k: v for k, v in vars(args).items() if k not in ("output", "sql_out")}
    meta |= {"start_date": START_DATE.isoformat(),
             "end_date": (START_DATE + timedelta(days=args.days - 1)).isoformat(), "timezone": "+07:00",
             "rows": {k: len(v) for k, v in sorted(ref.items())}}
    write_sql(args.sql_out, ref, args.seed)
    write_ground_truth(args.output, meta, scenarios, drivers_rollup, orgs, users)
    print(f"[+] {args.sql_out}: {meta['rows']}")
    print(f"[+] {args.output}: {len(orgs)} org rows, {len(users)} user rows, {len(drivers_rollup)} driver rollup rows")


if __name__ == "__main__":
    main()
