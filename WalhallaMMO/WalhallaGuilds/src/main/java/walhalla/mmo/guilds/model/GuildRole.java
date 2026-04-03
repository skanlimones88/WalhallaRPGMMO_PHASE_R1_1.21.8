package walhalla.mmo.guilds.model;

public enum GuildRole {
    LEADER, OFFICER, MEMBER;

    public boolean canInvite()   { return this == LEADER || this == OFFICER; }
    public boolean canKick()     { return this == LEADER || this == OFFICER; }
    public boolean canDeposit()  { return true; }
    public boolean canWithdraw() { return this == LEADER || this == OFFICER; }
    public boolean canDisband()  { return this == LEADER; }
    public boolean canSetPrimeTime() { return this == LEADER; }
}
