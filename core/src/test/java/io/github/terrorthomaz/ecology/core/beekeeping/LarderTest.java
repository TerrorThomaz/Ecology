package io.github.terrorthomaz.ecology.core.beekeeping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class LarderTest {
    @Test
    void takesWhatThereIsLeastOf() {
        Larder larder = new Larder(6, 1);
        assertEquals(BeeGoods.HONEY, larder.wanted());
        larder.harvest(BeeGoods.HONEY);
        larder.harvest(BeeGoods.HONEY);
        assertEquals(BeeGoods.HONEYCOMB, larder.wanted());
    }

    @Test
    void aFullHiveGivesWhatAPlayerGets() {
        Larder larder = new Larder();
        larder.harvest(BeeGoods.HONEYCOMB);
        larder.harvest(BeeGoods.HONEY);
        assertEquals(3, larder.count(BeeGoods.HONEYCOMB));
        assertEquals(1, larder.count(BeeGoods.HONEY));
    }

    @Test
    void leavesTheHivesAloneWhenItHasEnough() {
        Larder larder = new Larder();
        int harvests = 0;
        while (larder.wanted() != null) {
            larder.harvest(larder.wanted());
            harvests++;
        }
        assertEquals(16, harvests);
        assertEquals(24, larder.count(BeeGoods.HONEYCOMB));
        assertEquals(8, larder.count(BeeGoods.HONEY));
        larder.sold(BeeGoods.HONEY);
        assertEquals(BeeGoods.HONEY, larder.wanted());
    }

    @Test
    void sellsOnlyWholeSales() {
        Larder larder = new Larder(5, 0);
        assertEquals(1, larder.sales(BeeGoods.HONEYCOMB));
        assertEquals(0, larder.sales(BeeGoods.HONEY));
        larder.sold(BeeGoods.HONEYCOMB);
        assertEquals(2, larder.count(BeeGoods.HONEYCOMB));
        assertEquals(0, larder.sales(BeeGoods.HONEYCOMB));
    }

    @Test
    void survivesStrangeSavedNumbers() {
        Larder larder = new Larder(-4, 1_000);
        assertEquals(0, larder.count(BeeGoods.HONEYCOMB));
        assertEquals(8, larder.count(BeeGoods.HONEY));
        larder.wanted();
        assertNull(new Larder(24, 8).wanted());
    }
}
