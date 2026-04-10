package walhalla.mmo.guilds.model;

public enum GuildRole {
    // Canon roles (BASE_CONCEPT_v1)
    FUNDADOR,
    LIDER,
    ESTRATEGA,
    CAPITAN,
    MIEMBRO,
    RECLUTA,

    // Legacy aliases kept for DB/backward compatibility
    LEADER,
    OFFICER,
    MEMBER;

    public GuildRole canonical() {
        return switch (this) {
            case LEADER -> LIDER;
            case OFFICER -> CAPITAN;
            case MEMBER -> MIEMBRO;
            default -> this;
        };
    }

    public int authorityLevel() {
        return switch (canonical()) {
            case FUNDADOR -> 5;
            case LIDER -> 4;
            case ESTRATEGA -> 3;
            case CAPITAN -> 2;
            case MIEMBRO -> 1;
            case RECLUTA -> 0;
            default -> 0;
        };
    }

    public boolean isLeadershipRole() {
        GuildRole c = canonical();
        return c == FUNDADOR || c == LIDER;
    }

    public boolean canInvite() {
        return authorityLevel() >= CAPITAN.authorityLevel();
    }

    public boolean canKick() {
        return authorityLevel() >= CAPITAN.authorityLevel();
    }

    public boolean canDeposit() {
        return true;
    }

    public boolean canWithdraw() {
        return authorityLevel() >= CAPITAN.authorityLevel();
    }

    public boolean canDisband() {
        GuildRole c = canonical();
        return c == FUNDADOR || c == LIDER;
    }

    public boolean canSetPrimeTime() {
        return authorityLevel() >= ESTRATEGA.authorityLevel();
    }

    public static GuildRole fromStorage(String raw) {
        if (raw == null || raw.isBlank()) return RECLUTA;
        String normalized = raw.trim().toUpperCase();
        return switch (normalized) {
            case "FOUNDER", "FUNDADOR" -> FUNDADOR;
            case "LIDER", "LIDER_GREMIO", "LEADER" -> LIDER;
            case "ESTRATEGA", "STRATEGIST" -> ESTRATEGA;
            case "CAPITAN", "CAPTAIN", "OFFICER" -> CAPITAN;
            case "MIEMBRO", "MEMBER" -> MIEMBRO;
            case "RECLUTA", "RECRUIT" -> RECLUTA;
            default -> {
                try {
                    yield GuildRole.valueOf(normalized).canonical();
                } catch (IllegalArgumentException ignored) {
                    yield RECLUTA;
                }
            }
        };
    }
}
