package walhalla.mmo.core.api.player;

public enum Branch {

    // Combat branches
    GUERRERO("Guerrero", BranchType.COMBAT),
    MAGO("Mago", BranchType.COMBAT),
    TANQUE("Tanque", BranchType.COMBAT),
    CAZADOR("Cazador", BranchType.COMBAT),

    // Trade branches
    LENYADOR("Leñador", BranchType.TRADE),
    MINERO("Minero", BranchType.TRADE),
    HERRERO("Herrero", BranchType.TRADE),
    PESCADOR("Pescador", BranchType.TRADE),
    DON_HIERBAS("Don de Hierbas", BranchType.TRADE);

    private final String displayName;
    private final BranchType type;

    Branch(String displayName, BranchType type) {
        this.displayName = displayName;
        this.type = type;
    }

    public String getDisplayName() { return displayName; }
    public BranchType getType() { return type; }
    public boolean isCombat() { return type == BranchType.COMBAT; }
    public boolean isTrade() { return type == BranchType.TRADE; }

    public enum BranchType {
        COMBAT, TRADE
    }
}
