package Registers;

import com.google.gson.*;
import utilities.PathResolver;

import java.io.*;
import java.util.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public class RegisterManager {

    private static final String HEADER_FILE = "header.json";

    private static final String WORKSPACE_FILE = "workspace.json"; // view state only, git-ignored

    private final String assetsPath;
    private final File headerFile;
    private final File workspaceFile;

    private int lastVisitedRegisterId = -1;
    private List<RegisterEntry> registers = new ArrayList<>();

    private boolean registersBranchCollapsed = false;
    private boolean unrecognizedBranchCollapsed = false;

    // register file name -> ids of its collapsed Entries. No key = not migrated yet.
    private final Map<String, Set<Integer>> collapsed = new TreeMap<>();

    public static class RegisterEntry {
        public int id;
        public String name;
        public String file;
        public int order;

        public RegisterEntry(int id, String name, String file, int order) {
            this.id = id;
            this.name = name;
            this.file = file;
            this.order = order;
        }
    }

    public RegisterManager() {
        assetsPath = PathResolver.getDataDirPath();
        headerFile = new File(assetsPath, HEADER_FILE);
        workspaceFile = new File(assetsPath, WORKSPACE_FILE);
        ensureGitignore();
        loadOrInitHeader();
    }

    // ── Header load / init ──────────────────────────────────────────
    private void loadOrInitHeader() {
        if (headerFile.exists()) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(headerFile), StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) sb.append(line).append("\n");

                JsonObject root = JsonParser.parseString(sb.toString()).getAsJsonObject();
                registers.clear();
                for (JsonElement el : root.getAsJsonArray("registers")) {
                    JsonObject obj = el.getAsJsonObject();
                    registers.add(new RegisterEntry(
                            obj.get("id").getAsInt(),
                            obj.get("name").getAsString(),
                            obj.get("file").getAsString(),
                            obj.get("order").getAsInt()
                    ));
                }
                loadWorkspace(root);

            } catch (Exception e) {
                e.printStackTrace();
                try { // keep the unreadable header so register names can be recovered
                    Files.copy(headerFile.toPath(), new File(assetsPath, HEADER_FILE + "." + System.currentTimeMillis() + ".bak").toPath());
                } catch (IOException backupError) {
                    throw new UncheckedIOException("header.json is unreadable and could not be backed up", backupError);
                }
                createFreshHeaderWithFirstRegister();
            }
        } else {
            createFreshHeaderWithFirstRegister();
        }
    }

    private void createFreshHeaderWithFirstRegister() {
        registers.clear();

        // Migration: adopt existing v7/v8 data.json as Register 1 instead of
        // creating a new empty file, so nothing gets "lost" on first launch.
        File legacyDataFile = new File(assetsPath, "data.json");
        String filename = legacyDataFile.exists() ? "data.json" : "register_1.json";

        RegisterEntry defaultEntry = new RegisterEntry(1, "Register 1", filename, 0);
        registers.add(defaultEntry);
        lastVisitedRegisterId = 1;

        if (!legacyDataFile.exists()) {
            writeEmptyRegisterFile(filename);
        }
        saveWorkspace();
        saveHeader();
    }

    private void writeEmptyRegisterFile(String filename) {
        File f = new File(assetsPath, filename);
        if (!f.exists()) {
            try (PrintWriter writer = new PrintWriter(
                    new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8))) {
                writer.print("[]");
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    // ── Workspace (view state) ──────────────────────────────────────
    private void loadWorkspace(JsonObject headerRoot) {
        boolean firstRun = !workspaceFile.exists();
        JsonObject state = headerRoot; // first run: migrate the old values out of header.json

        if (!firstRun) {
            try {
                state = JsonParser.parseString(
                        Files.readString(workspaceFile.toPath())).getAsJsonObject();
            } catch (Exception e) {
                e.printStackTrace();
                state = new JsonObject(); // bad workspace file: use defaults, never reset the registers
            }
        }

        try {
            registersBranchCollapsed = state.has("registersBranchCollapsed") && state.get("registersBranchCollapsed").getAsBoolean();
            unrecognizedBranchCollapsed = state.has("unrecognizedBranchCollapsed") && state.get("unrecognizedBranchCollapsed").getAsBoolean();
        } catch (Exception e) {
            e.printStackTrace();
        }

        // May be absent, stale or malformed -- fall back to the first register in order.
        List<RegisterEntry> sorted = getRegisters();
        lastVisitedRegisterId = sorted.isEmpty() ? -1 : sorted.get(0).id;
        try {
            if (state.has("lastVisitedRegisterId")) {
                int storedId = state.get("lastVisitedRegisterId").getAsInt();
                if (getRegisterById(storedId) != null) lastVisitedRegisterId = storedId;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        collapsed.clear();
        if (state.has("collapsedEntries") && state.get("collapsedEntries").isJsonObject()) {
            for (Map.Entry<String, JsonElement> register : state.getAsJsonObject("collapsedEntries").entrySet()) {
                try {
                    Set<Integer> ids = new TreeSet<>();
                    for (JsonElement id : register.getValue().getAsJsonArray()) ids.add(id.getAsInt());
                    collapsed.put(register.getKey(), ids);
                } catch (Exception e) {
                    e.printStackTrace(); // skip only the bad register
                }
            }
        }

        if (firstRun) {
            boolean hasOldFields = headerRoot.has("lastVisitedRegisterId")
                    || headerRoot.has("registersBranchCollapsed")
                    || headerRoot.has("unrecognizedBranchCollapsed");
            // rewrite header.json only if there is something to remove, and it is safely saved elsewhere
            if (saveWorkspace() && hasOldFields) saveHeader();
        }
    }

    /** Collapsed Entry ids for a register file, or null if it has not been migrated. */
    public Set<Integer> getCollapsedEntries(String registerFile) {
        Set<Integer> ids = collapsed.get(registerFile);
        return ids == null ? null : new HashSet<>(ids);
    }

    /** Returns false if workspace.json could not be written. */
    public boolean setCollapsedEntries(String registerFile, Set<Integer> ids) {
        Set<Integer> old = collapsed.get(registerFile);
        if (ids.equals(old) && workspaceFile.exists()) return true;
        collapsed.put(registerFile, new TreeSet<>(ids));
        if (saveWorkspace()) return true;
        if (old == null) collapsed.remove(registerFile);
        else collapsed.put(registerFile, old);
        return false;
    }

    private boolean saveWorkspace() {
        JsonObject root = new JsonObject();
        root.addProperty("lastVisitedRegisterId", lastVisitedRegisterId);
        root.addProperty("registersBranchCollapsed", registersBranchCollapsed);
        root.addProperty("unrecognizedBranchCollapsed", unrecognizedBranchCollapsed);
        JsonObject entries = new JsonObject();
        collapsed.forEach((file, ids) -> {
            JsonArray arr = new JsonArray();
            ids.forEach(arr::add);
            entries.add(file, arr);
        });
        root.add("collapsedEntries", entries);
        return writeJson(workspaceFile, root);
    }

    private void ensureGitignore() {
        File gitignore = new File(assetsPath, ".gitignore");
        try {
            String content = gitignore.exists() ? Files.readString(gitignore.toPath()) : "";
            List<String> lines = content.lines().map(String::trim).toList();
            StringBuilder updated = new StringBuilder(content);
            for (String rule : new String[]{WORKSPACE_FILE, "*.bak", "*.tmp"}) {
                if (lines.contains(rule)) continue;
                if (updated.length() > 0 && updated.charAt(updated.length() - 1) != '\n') updated.append('\n');
                updated.append(rule).append('\n');
            }
            if (!updated.toString().equals(content)) writeAtomically(gitignore, updated.toString());
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /** Writes to a temp file, then swaps it in, so a failed write leaves the old file intact. */
    public static void writeAtomically(File target, String content) throws IOException {
        File temp = new File(target.getAbsolutePath() + ".tmp");
        Files.writeString(temp.toPath(), content);
        // Windows refuses the swap while another program has the target open, so retry briefly.
        for (int attempt = 1; ; attempt++) {
            try {
                try {
                    Files.move(temp.toPath(), target.toPath(),
                            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                return;
            } catch (AccessDeniedException e) {
                if (attempt == 5) {
                    temp.delete();
                    throw e;
                }
                try {
                    Thread.sleep(50L * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    private boolean writeJson(File target, JsonObject root) {
        try {
            writeAtomically(target, new GsonBuilder().setPrettyPrinting().create().toJson(root));
            return true;
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
    }

    public void saveHeader() {
        JsonObject root = new JsonObject();
        JsonArray arr = new JsonArray();
        for (RegisterEntry r : getRegisters()) { // sorted by order
            JsonObject obj = new JsonObject();
            obj.addProperty("id", r.id);
            obj.addProperty("name", r.name);
            obj.addProperty("file", r.file);
            obj.addProperty("order", r.order);
            arr.add(obj);
        }
        root.add("registers", arr);

        writeJson(headerFile, root);
    }

    // ── Accessors ────────────────────────────────────────────────────
    public boolean isRegistersBranchCollapsed() { return registersBranchCollapsed; }
    public boolean isUnrecognizedBranchCollapsed() { return unrecognizedBranchCollapsed; }

    public void setRegistersBranchCollapsed(boolean collapsed) {
        if (registersBranchCollapsed == collapsed) return;
        registersBranchCollapsed = collapsed;
        saveWorkspace();
    }

    public void setUnrecognizedBranchCollapsed(boolean collapsed) {
        if (unrecognizedBranchCollapsed == collapsed) return;
        unrecognizedBranchCollapsed = collapsed;
        saveWorkspace();
    }
    public List<RegisterEntry> getRegisters() {
        List<RegisterEntry> sorted = new ArrayList<>(registers);
        sorted.sort(Comparator.comparingInt(r -> r.order));
        return sorted;
    }

    public RegisterEntry getRegisterById(int id) {
        for (RegisterEntry r : registers) if (r.id == id) return r;
        return null;
    }

    public RegisterEntry getLastVisitedRegister() {
        return getRegisterById(lastVisitedRegisterId);
    }

    public int getLastVisitedRegisterId() {
        return lastVisitedRegisterId;
    }

    public void setLastVisited(int id) {
        if (getRegisterById(id) != null) {
            lastVisitedRegisterId = id;
            saveWorkspace();
        }
    }

    public String getRegisterFilePath(RegisterEntry entry) {
        return new File(assetsPath, entry.file).getAbsolutePath();
    }

    // ── CRUD — wired up starting Phase 3/4, dormant for now ─────────
    public RegisterEntry createRegister(String name) {
        int newId = nextId();
        String finalName = (name == null || name.trim().isEmpty())
                ? "Register " + (registers.size() + 1)
                : name.trim();
        String filename = "register_" + newId + ".json";
        writeEmptyRegisterFile(filename);

        RegisterEntry entry = new RegisterEntry(newId, finalName, filename, registers.size());
        registers.add(entry);
        saveHeader();
        return entry;
    }

    public void renameRegister(int id, String newName) {
        RegisterEntry entry = getRegisterById(id);
        if (entry != null && newName != null && !newName.trim().isEmpty()) {
            entry.name = newName.trim();
            saveHeader();
        }
    }

    public void reorder(int id, int direction) {
        List<RegisterEntry> sorted = getRegisters();
        int index = -1;
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).id == id) { index = i; break; }
        }
        int swapIndex = index + direction;
        if (index == -1 || swapIndex < 0 || swapIndex >= sorted.size()) return;

        RegisterEntry a = sorted.get(index);
        RegisterEntry b = sorted.get(swapIndex);
        int tmp = a.order;
        a.order = b.order;
        b.order = tmp;
        saveHeader();
    }

    public boolean deleteRegister(int id, boolean deleteFile) {
        RegisterEntry entry = getRegisterById(id);
        if (entry == null) return false;

        registers.remove(entry);
        collapsed.remove(entry.file); // ids and file names get reused

        if (deleteFile) {
            File f = new File(assetsPath, entry.file);
            if (f.exists()) f.delete();
        }

        List<RegisterEntry> sorted = getRegisters();
        for (int i = 0; i < sorted.size(); i++) sorted.get(i).order = i;

        if (lastVisitedRegisterId == id) {
            lastVisitedRegisterId = sorted.isEmpty() ? -1 : sorted.get(0).id;
        }

        saveWorkspace();
        saveHeader();
        return true;
    }

    // ── Unrecognized register detection ─────────────────────────────
    public List<String> scanUnrecognizedFiles() {
        List<String> result = new ArrayList<>();
        File dir = new File(assetsPath);
        File[] files = dir.listFiles((d, name) -> name.endsWith(".json") && !name.equals(HEADER_FILE) && !name.equals(WORKSPACE_FILE));
        if (files == null) return result;

        Set<String> knownFiles = new HashSet<>();
        for (RegisterEntry r : registers) knownFiles.add(r.file);

        for (File f : files) {
            if (knownFiles.contains(f.getName())) continue;
            if (isValidRegisterSchema(f)) result.add(f.getName());
        }
        return result;
    }

    private boolean isValidRegisterSchema(File f) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) sb.append(line).append("\n");

            JsonArray arr = JsonParser.parseString(sb.toString()).getAsJsonArray();
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) return false;
                JsonObject obj = el.getAsJsonObject();
                if (!obj.has("ID") || !obj.has("parentID") || !obj.has("TXT")
                        || !obj.has("isDone") || !obj.has("isSub") || !obj.has("isCollapsed")) {
                    return false;
                }
            }
            return true; // empty array [] also counts as a valid register
        } catch (Exception e) {
            return false;
        }
    }

    public RegisterEntry recognizeFile(String filename, String name) {
        int newId = nextId();
        String finalName = (name == null || name.trim().isEmpty())
                ? "Register " + (registers.size() + 1)
                : name.trim();

        RegisterEntry entry = new RegisterEntry(newId, finalName, filename, registers.size());
        registers.add(entry);
        saveHeader();
        return entry;
    }

    private int nextId() {
        int max = 0;
        for (RegisterEntry r : registers) max = Math.max(max, r.id);
        return max + 1;
    }

    public static class UnrecognizedEntry {
        public final String filename;
        public final String displayName;

        public UnrecognizedEntry(String filename, String displayName) {
            this.filename = filename;
            this.displayName = displayName;
        }
    }

    public List<UnrecognizedEntry> getUnrecognizedEntries() {
        List<UnrecognizedEntry> result = new ArrayList<>();
        List<String> filenames = scanUnrecognizedFiles();
        for (int i = 0; i < filenames.size(); i++) {
            result.add(new UnrecognizedEntry(filenames.get(i), "Unrecognized Reg" + (i + 1)));
        }
        return result;
    }

    public String getAssetsPathPublic() {
        return assetsPath;
    }
}