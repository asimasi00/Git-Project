package mygit.core;

public class Conflict {
    private final String filePath;
    private final String oursContent;
    private final String theirsContent;
    private final boolean oursDeleted;
    private final boolean theirsDeleted;

    public Conflict(String filePath, String oursContent, String theirsContent, boolean oursDeleted, boolean theirsDeleted) {
        this.filePath = filePath;
        this.oursContent = oursContent;
        this.theirsContent = theirsContent;
        this.oursDeleted = oursDeleted;
        this.theirsDeleted = theirsDeleted;
    }

    public String getFilePath() {
        return filePath;
    }

    public String getOursContent() {
        return oursContent;
    }

    public String getTheirsContent() {
        return theirsContent;
    }

    public boolean isOursDeleted() {
        return oursDeleted;
    }

    public boolean isTheirsDeleted() {
        return theirsDeleted;
    }
}