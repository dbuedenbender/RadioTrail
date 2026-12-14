package io.github.dbuedenbender.radiotrail.cellular;

import io.github.dbuedenbender.radiotrail.export.Csv;
import io.github.dbuedenbender.radiotrail.i18n.I18n;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Export of the reported cells as CSV for Excel. */
public final class CellExport {

    private CellExport() {
    }

    public static void writeCellsCsv(Path file, List<Cell> cells) throws IOException {
        Csv.write(file, I18n.t("csv.cells.header"), cells, c -> new String[] {
            I18n.t(c.serving() ? "cell.role.serving" : "cell.role.neighbor"), c.technology(),
            Csv.opt(c.providerId()), Csv.text(CellMath.operator(c.providerId())), Csv.text(c.band()),
            Csv.opt(c.channel()), Csv.num(c.downlinkMHz(), 1), Csv.opt(c.cellId()), Csv.opt(c.site()),
            Csv.opt(c.areaCode()), Csv.opt(c.physicalId()), Csv.num(c.signalDbm(), 1), Csv.num(c.qualityDb(), 1),
            Csv.num(c.snrDb(), 1), Csv.opt(c.timingAdvance()), Csv.num(c.distanceMeters(), 0)});
    }
}
