package com.github.tianma8023.smscode.utils;

import com.github.tianma8023.smscode.entity.FillRecord;
import com.github.tianma8023.smscode.entity.SiteProfile;

import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class FillRecordTest {

    @Test
    public void recordIsRestored() {
        FillRecord record = new FillRecord(5, FillRecord.Result.NO_PAGE, "", "", true);
        assertEquals(record.toString(), FillRecord.parse(record.toString()).toString());
        assertNull(FillRecord.parse(""));
        assertNull(FillRecord.parse("5\tUNKNOWN\ta\tb\ttrue"));
    }

    @Test
    public void siteIsRestoredAndCorrected() {
        SiteProfile site = new SiteProfile("browser", "a.test");
        site.action = SiteProfile.Action.COPY;
        site.learn("x");
        site.avoid("x");
        site.learn("y");
        SiteProfile restored = SiteProfile.parse(site.toString());
        assertEquals(site.toString(), restored.toString());
        assertEquals(Collections.singleton("y"), restored.getLearned());
        assertEquals(Collections.singleton("x"), restored.getAvoided());
        restored.learn("x");
        assertEquals(Collections.emptySet(), restored.getAvoided());
        assertNull(SiteProfile.parse(""));
    }
}
