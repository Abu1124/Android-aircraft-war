package edu.hitsz.rank;

import java.util.List;

/** Run against an EMPTY isolated DAO. Teammate can reuse for file/SQLite implementations. */
public final class RankDaoContract {
    public interface Assert { void check(boolean condition, String message); }
    public static void verify(RankDao dao, Assert assertion) {
        assertion.check(dao.listByDifficulty(0).isEmpty(), "DAO empty query returns non-null empty list");
        RankRecord first = new RankRecord(0, " 同名 ", 200, 1000, 0, "contract-1");
        long id1 = dao.insert(first);
        long id2 = dao.insert(new RankRecord(0, "同名", 200, 1000, 0, "contract-2"));
        long id3 = dao.insert(new RankRecord(0, "高分", 500, 900, 0, "contract-3"));
        dao.insert(new RankRecord(0, "普通", 999, 900, 1, "contract-4"));
        assertion.check(id1 > 0 && id2 > id1 && id3 > id2, "DAO generates stable increasing positive IDs");
        List<RankRecord> rows = dao.listByDifficulty(0);
        assertion.check(rows.size() == 3 && rows.get(0).getId() == id3 && rows.get(1).getId() == id2
                && rows.get(2).getId() == id1, "DAO sorts score DESC then time DESC then id DESC and filters mode");
        assertion.check(rows.get(2).getName().equals("同名"), "model trims names");
        rows.clear();
        assertion.check(dao.listByDifficulty(0).size() == 3, "query result is a detached list");
        assertion.check(dao.insert(first) == id1 && dao.listByDifficulty(0).size() == 3, "same submission retry is idempotent");
        boolean conflict = false;
        try { dao.insert(new RankRecord(0, "changed", 200, 1000, 0, "contract-1")); }
        catch (RankStorageException expected) { conflict = true; }
        assertion.check(conflict, "same key with different payload fails explicitly");
        assertion.check(dao.deleteById(id2) && dao.listByDifficulty(0).size() == 2
                && dao.listByDifficulty(0).get(1).getId() == id1, "delete removes only selected ID among duplicate names/scores");
        assertion.check(!dao.deleteById(id2), "deleting missing ID returns false");
        boolean invalid = false;
        try { dao.listByDifficulty(3); } catch (IllegalArgumentException expected) { invalid = true; }
        assertion.check(invalid, "invalid difficulty is rejected");
    }
}
