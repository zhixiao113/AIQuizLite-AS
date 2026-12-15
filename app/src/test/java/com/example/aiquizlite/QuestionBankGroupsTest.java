package com.example.aiquizlite;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class QuestionBankGroupsTest {
    @Test public void oldOrCorruptPreferencesDoNotHideExistingBanks() {
        for (String input : Arrays.asList("{}", "", "{broken")) {
            QuestionBankGroups state = QuestionBankGroups.decode(input);
            assertTrue(state.all().isEmpty());
            assertNull(state.groupOf("existing-bank"));
        }
    }

    @Test public void moveRenameAndDissolveAreMembershipOnly() {
        QuestionBankGroups state = new QuestionBankGroups();
        QuestionBankGroups.Group first = state.create("Datacom");
        QuestionBankGroups.Group second = state.create("其他");
        state.move(Arrays.asList("01", "02", "03"), first);
        state.move(Collections.singletonList("02"), second);
        state.rename(first, " Datacom H12-821 ");
        assertSame(second, state.groupOf("02"));
        assertEquals("Datacom H12-821", state.groupOf("01").name);
        state.dissolve(first);
        assertNull(state.groupOf("01"));
        assertNull(state.groupOf("03"));
        assertSame(second, state.groupOf("02"));
        assertNull(state.groupOf("new-import"));
    }

    @Test public void restorationRetainsMembershipAndExpansionAndPrunesRemovedBanks() {
        QuestionBankGroups state = new QuestionBankGroups();
        QuestionBankGroups.Group group = state.create("Datacom");
        group.expanded = true;
        state.move(Arrays.asList("01", "02"), group);
        QuestionBankGroups restored = QuestionBankGroups.decode(state.encode());
        assertEquals(group.id, restored.groupOf("01").id);
        assertTrue(restored.groupOf("02").expanded);
        assertTrue(restored.retainBanks(Collections.singletonList("01")));
        assertNull(restored.groupOf("02"));
        assertNotNull(restored.groupOf("01"));
    }

    @Test public void searchAndReorderWithinOnlyOneSection() {
        assertTrue(QuestionBankGroups.matches("Datacom 02卷", "  DATACOM  "));
        assertFalse(QuestionBankGroups.matches("01卷", "02"));
        List<String> all = new ArrayList<>(Arrays.asList("01", "other", "02", "03"));
        QuestionBankGroups.reorderWithin(all, Arrays.asList("01", "02", "03"), 2, 0);
        assertEquals(Arrays.asList("03", "other", "01", "02"), all);
    }

    @Test public void duplicateAndBlankNamesAreRejected() {
        QuestionBankGroups state = new QuestionBankGroups();
        state.create("Datacom");
        assertThrows(IllegalArgumentException.class, () -> state.create(" datacom "));
        assertThrows(IllegalArgumentException.class, () -> state.create(" "));
        assertEquals(1, state.all().size());
    }
}
