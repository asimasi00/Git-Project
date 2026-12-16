package mygit.algorithms;

import mygit.core.Conflict;

public class DiffEngine {
    public static final String MARKER_OURS = "<<<<<<< ours";
    public static final String MARKER_SEP = "=======";
    public static final String MARKER_THEIRS = ">>>>>>> theirs";

    public String formatConflict(Conflict conflict) {
        StringBuilder sb = new StringBuilder();
        sb.append(MARKER_OURS).append("\n");
        if (!conflict.isOursDeleted() && conflict.getOursContent() != null && !conflict.getOursContent().isEmpty()) {
            sb.append(conflict.getOursContent());
            if (!conflict.getOursContent().endsWith("\n")) {
                sb.append("\n");
            }
        }
        sb.append(MARKER_SEP).append("\n");
        if (!conflict.isTheirsDeleted() && conflict.getTheirsContent() != null && !conflict.getTheirsContent().isEmpty()) {
            sb.append(conflict.getTheirsContent());
            if (!conflict.getTheirsContent().endsWith("\n")) {
                sb.append("\n");
            }
        }
        sb.append(MARKER_THEIRS).append("\n");
        return sb.toString();
    }

    public boolean hasConflictMarkers(String content) {
        if (content == null || content.isEmpty()) {
            return false;
        }
        String[] lines = content.split("\\R");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("<<<<<<<") || trimmed.equals("=======") || trimmed.startsWith(">>>>>>>")) {
                return true;
            }
        }
        return false;
    }
}