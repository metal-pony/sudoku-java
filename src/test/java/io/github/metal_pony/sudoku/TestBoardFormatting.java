package io.github.metal_pony.sudoku;

import org.junit.jupiter.api.Test;

import static io.github.metal_pony.sudoku.Constants.SPACES;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class TestBoardFormatting {
    @Test
    void customEmptyCellsPreserveDigitsAndRegionBorders() {
        int[] digits = new int[SPACES];
        digits[0] = 1;
        digits[SPACES - 1] = 9;
        Sudoku board = new Sudoku(digits);

        String full = board.toFullString();
        assertEquals(SPACES - 2, full.chars().filter(c -> c == '.').count());
        assertEquals(full.replace('.', '_'), board.toFullString('_'));
        assertEquals(full.replace('.', ' '), Sudoku.toFullString(digits, ' '));

        String medium = Sudoku.toMedString(digits, '.');
        assertEquals(medium.replace('.', ' '), board.toMedString());
        assertEquals(medium.replace('.', '_'), board.toMedString('_'));
    }

    @Test
    void customEmptyMaskCellsPreserveSetBits() {
        Mask mask = new Mask().setBit(0).setBit(SPACES - 1);
        String medium = mask.toMedString();

        assertEquals(SPACES - 2, medium.chars().filter(c -> c == '.').count());
        assertEquals(medium.replace('.', '0'), mask.toMedString('0'));
    }
}
