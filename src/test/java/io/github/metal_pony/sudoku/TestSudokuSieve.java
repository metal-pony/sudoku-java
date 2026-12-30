package io.github.metal_pony.sudoku;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.google.gson.Gson;
import com.google.gson.stream.JsonReader;

import io.github.metal_pony.sudoku.util.ArraysUtil;

import static io.github.metal_pony.sudoku.Constants.*;

public class TestSudokuSieve {
    // Location of SudokuSieves json files.
    private static final String FIXTURES_RESOURCE_LVL2 = "/sieve-fixtures-lvl-2.json";
    private static final String FIXTURES_RESOURCE_LVL3 = "/sieve-fixtures-lvl-3.json";

    // Reads the json test fixtures (array of SudokuSieve) from resources.
    private static List<Sieve> readTestFixtures(String resourcePath) {
        Gson gson = Main.buildGsonForSudoku();
        InputStream fixtureStream = TestSudokuSieve.class.getResourceAsStream(resourcePath);
        JsonReader reader = gson.newJsonReader(new InputStreamReader(fixtureStream));
        Sieve[] sieves = gson.fromJson(reader, Sieve[].class);
        return Arrays.asList(sieves);
    }

    /** List of valid SudokuSieves, seeded with digitCombos(2).*/
    private static List<Sieve> fixtures2;
    /** List of valid SudokuSieves, seeded with digitCombos(3).*/
    private static List<Sieve> fixtures3;

    @BeforeAll
    static void beforeAll() {
        fixtures2 = readTestFixtures(FIXTURES_RESOURCE_LVL2);
        if (fixtures2.isEmpty())
            throw new RuntimeException("Test fixtures2 did not load properly!");

        fixtures3 = readTestFixtures(FIXTURES_RESOURCE_LVL3);
        if (fixtures3.isEmpty())
            throw new RuntimeException("Test fixtures3 did not load properly!");
    }

    /** Returns a random sieve fixture (either 2 or 3).*/
    static Sieve getRandomFixture() {
        ThreadLocalRandom rand = ThreadLocalRandom.current();
        List<Sieve> list = (rand.nextDouble() < 0.5) ? fixtures2 : fixtures3;
        return ArraysUtil.chooseRandom(list);
    }

    @Test
    void fixtureConfigsAreValid() {
        assertTrue(fixtures2.size() > 0);
        fixtures2.forEach(f -> {
            Sudoku config = f.config();
            assertTrue(config.isSolved());
            assertTrue(config.isSolved());
        });
        assertTrue(fixtures3.size() > 0);
        fixtures3.forEach(f -> {
            Sudoku config = f.config();
            assertTrue(config.isSolved());
            assertTrue(config.isSolved());
        });
    }

    @Test
    void seed_resultsMatchFixture2() {
        for (int i = 0; i < fixtures2.size(); i++) {
            Sieve fixture = fixtures2.get(i);
            Sudoku config = fixture.config();
            List<Mask> fixtureItems = fixture.items(new ArrayList<>());

            Sieve subject = new Sieve(config);
            assertEquals(0, subject.size());
            subject.seed();
            List<Mask> subjectItems = subject.items(new ArrayList<>());

            assertEquals(fixture.size(), subject.size());
            for (int j = 0; j < fixtureItems.size(); j++) {
                Mask fItem = fixtureItems.get(j);
                Mask subjItem = subjectItems.get(j);

                assertEquals(fItem, subjItem, String.format(
                    "Expected item was not found in seeded sieve:\n[%s] %s",
                    fItem.toBigInt().toString(), fItem.toStringDots()
                ));
            }
        }
    }

    @Test
    void seed_resultsMatchFixture3() {
        for (int i = 0; i < fixtures3.size(); i++) {
            Sieve fixture = fixtures3.get(i);
            Sudoku config = fixture.config();
            List<Mask> fixtureItems = fixture.items(new ArrayList<>());

            Sieve subject = new Sieve(config);
            assertEquals(0, subject.size());
            subject.seed(3);
            List<Mask> subjectItems = subject.items(new ArrayList<>());

            assertEquals(fixture.size(), subject.size());
            for (int j = 0; j < fixtureItems.size(); j++) {
                Mask fItem = fixtureItems.get(j);
                Mask subjItem = subjectItems.get(j);

                assertEquals(fItem, subjItem, String.format(
                    "Expected item was not found in seeded sieve:\n[%s] %s",
                    fItem.toBigInt().toString(), fItem.toStringDots()
                ));
            }
        }
    }

    @Test
    void seedThreaded_resultsMatchFixture2() {
        for (int i = 0; i < fixtures2.size(); i++) {
            Sieve fixture = fixtures2.get(i);
            Sudoku config = fixture.config();
            List<Mask> fixtureItems = fixture.items(new ArrayList<>());

            List.of(1, 2, 8, 16, 64).forEach(numThreads -> {
                Sieve subject = new Sieve(config);
                assertEquals(0, subject.size());

                List<Runnable> seedWork = new ArrayList<>();
                subject.digitCombos(2).forEach(mask -> {
                    seedWork.add(() -> subject.searchForUAs(mask));
                });
                Main.runWithThreads(seedWork, numThreads);

                List<Mask> subjectItems = subject.items(new ArrayList<>());
                assertEquals(fixture.size(), subject.size());
                for (int j = 0; j < fixtureItems.size(); j++) {
                    Mask fItem = fixtureItems.get(j);
                    Mask subjItem = subjectItems.get(j);

                    assertEquals(fItem, subjItem, String.format(
                        "Expected item was not found in seeded sieve:\n[%s] %s",
                        fItem.toBigInt().toString(), fItem.toStringDots()
                    ));
                }
            });
        }
    }

    @Test
    void seedThreaded_resultsMatchFixture3() {
        for (int i = 0; i < fixtures3.size(); i++) {
            Sieve fixture = fixtures3.get(i);
            Sudoku config = fixture.config();
            List<Mask> fixtureItems = fixture.items(new ArrayList<>());

            List.of(1, 2, 8, 16, 64).forEach(numThreads -> {
                Sieve subject = new Sieve(config);
                assertEquals(0, subject.size());

                List<Runnable> seedWork = new ArrayList<>();
                subject.digitCombos(3).forEach(mask -> {
                    seedWork.add(() -> subject.searchForUAs(mask));
                });
                Main.runWithThreads(seedWork, numThreads);

                List<Mask> subjectItems = subject.items(new ArrayList<>());
                assertEquals(fixture.size(), subject.size());
                for (int j = 0; j < fixtureItems.size(); j++) {
                    Mask fItem = fixtureItems.get(j);
                    Mask subjItem = subjectItems.get(j);

                    assertEquals(fItem, subjItem, String.format(
                        "Expected item was not found in seeded sieve:\n[%s] %s",
                        fItem.toBigInt().toString(), fItem.toStringDots()
                    ));
                }
            });
        }
    }

    @Test
    void copyConstructor() {
        // When input is null, throws NullPointer
        assertThrows(NullPointerException.class, () -> {
            new Sieve((Sieve)null);
        });

        // Copy empty sieve
        Sudoku srcConfig = Sudoku.generateConfig();
        Sieve source = new Sieve(srcConfig);

        Sieve copy = new Sieve(source);
        assertEquals(0, copy.size());
        assertNull(copy.first());
        assertEquals(0, copy.items().size());

        for (int i = 0; i < fixtures2.size(); i++) {
            source = fixtures2.get(i);
            copy = new Sieve(source);
            assertEquals(source.size(), copy.size());
            assertEquals(source.items(new ArrayList<>()), copy.items(new ArrayList<>()));
        }
    }

    @Test
    void testRemoveOverlapping_thenAddItemsBack() {
        ThreadLocalRandom rand = ThreadLocalRandom.current();
        Sieve fixture = fixtures2.get(rand.nextInt(fixtures2.size()));

        // Only modify subject; never fixture.
        Sieve subject = new Sieve(fixture);
        assertEquals(fixture.items(), subject.items());

        for (int ci = 0; ci < SPACES; ci++) {
            List<Mask> removed = subject.removeOverlapping(ci);
            assertEquals(fixture.size(), subject.size() + removed.size());

            // Removed items overlap with the cell
            for (Mask removedItem : removed) {
                assertTrue(removedItem.testBit(ci));
            }

            // Remaining items do NOT overlap with the cell
            for (Mask remainingItem : subject.items()) {
                assertFalse(remainingItem.testBit(ci));
            }

            // Removed items can be added back again
            for (Mask removedItem : removed) {
                assertTrue(subject.add(removedItem));
            }

            // Items are now back in sync
            assertEquals(fixture.items(), subject.items());
        }
    }

    @Test
    void testIsDerivative() {
        Sieve subject = ArraysUtil.chooseRandom(fixtures3);
        // Do NOT modify list or items directly because they are shared among the tests below.
        List<Mask> items = subject.items(new ArrayList<>());

        // Always true when mask is empty, even if the sieve is empty.
        assertTrue(subject.isDerivative(new Mask()));
        Sieve emptySieve = new Sieve(Sudoku.generateConfig());
        assertTrue(emptySieve.isDerivative(new Mask()));

        for (int i = 0; i < items.size(); i++) {
            // Do NOT modify this item.
            Mask item = items.get(i);

            // Existing items are always considered derivatives.
            assertTrue(subject.isDerivative(item));

            // Existing items + bits = always a derivative.
            for (int bit : new Mask(item).flip().toIndices()) {
                assertTrue(subject.isDerivative(new Mask(item).setBit(bit)));
            }

            // Existing items - bits = NEVER a derivative.
            for (int bit : item.toIndices()) {
                assertFalse(subject.isDerivative(new Mask(item).unsetBit(bit)));
            }

            // Combinations of items are always derivatives.
            for (int j = i + 1; j < items.size(); j++) {
                Mask comboItem = new Mask(item).add(items.get(j));
                assertTrue(subject.isDerivative(comboItem));
            }
        }
    }

    @Test
    void validate() {
        List<Sieve> allFixtures = new ArrayList<>();
        allFixtures.addAll(fixtures2);
        allFixtures.addAll(fixtures3);

        for (Sieve subject : allFixtures) {
            // Do NOT modify list or items directly because they are shared among the tests below.
            List<Mask> items = subject.items(new ArrayList<>());

            // Empty mask = invalid
            assertFalse(subject.validate(new Mask()));
            // Full mask = invalid
            assertFalse(subject.validate(Mask.full()));

            for (int i = 0; i < items.size(); i++) {
                // Do NOT modify this item.
                Mask item = items.get(i);

                // Existing items = valid
                assertTrue(subject.validate(item));

                // Existing items + bits (i.e. derivative items) = invalid
                for (int bit : new Mask(item).flip().toIndices()) {
                    assertFalse(subject.validate(new Mask(item).setBit(bit)));
                }

                // Existing items - bits = invalid
                for (int bit : item.toIndices()) {
                    assertFalse(
                        subject.validate(new Mask(item).unsetBit(bit)),
                        String.format(
                            "%s\n%s",
                            subject.config().toString(),
                            new Mask(item).unsetBit(bit).toBigInt().toString()
                        )
                    );
                }
            }
        }

        // This combinatorial check was separated to conserve test runtime.
        Sieve subject = fixtures2.getFirst();
        List<Mask> items = subject.items(new ArrayList<>());
        for (int i = 0; i < items.size(); i++) {
            // Do NOT modify this item.
            Mask item = items.get(i);
            // Combinations of items = invalid
            for (int j = i + 1; j < items.size(); j++) {
                Mask comboItem = new Mask(item).add(items.get(j));
                assertFalse(subject.validate(comboItem));
            }
        }
    }

    @Test
    void byte_serialization() {
        List<Sieve> allFixtures = new ArrayList<>();
        allFixtures.addAll(fixtures2);
        allFixtures.addAll(fixtures3);

        for (Sieve subject : allFixtures) {
            Sieve deserialized = new Sieve(subject.toByteArray());
            assertEquals(subject.size(), deserialized.size());
            assertEquals(subject.config().toString(), deserialized.config().toString());

            List<Mask> subjectItems = subject.items(new ArrayList<>());
            List<Mask> items = deserialized.items(new ArrayList<>());
            assertEquals(subjectItems, items);
        }
    }
}
