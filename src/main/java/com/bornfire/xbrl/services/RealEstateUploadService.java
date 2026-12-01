/*
 * WHAT: Excel upload for the BRF REAL ESTATE option on the File Upload screen.
 * WHY: The sheet has to be saved into the existing Oracle table BRF_REAL_ESTATE.
 * HOW: The File Upload screen already posts the file to commonUploadFile.
 *      This class reads the sheet by column name, fills YES or NO from TYPE, STAGE
 *      and FIRST_SECOND_SUBSEQUENT_HOME_BUYER, then inserts the good rows with JdbcTemplate.
 *      The table columns are not changed.
 */
package com.bornfire.xbrl.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.bornfire.xbrl.util.ExcelUploadHelper;

@Service
public class RealEstateUploadService {

	/*
	 * WHAT: The Oracle table that receives the Excel rows.
	 * WHY: The report name on the screen is BRF REAL ESTATE.
	 * HOW: Every insert and the date check use this name.
	 */
	private static final String TABLE_NAME = "BRF_REAL_ESTATE";

	/*
	 * WHAT: A lock used while rows are written.
	 * WHY: A second click can send the same file again before the first insert is saved.
	 *      Both saves then write every row, so each account appears twice.
	 * HOW: The second save waits. It then sees the rows already stored for that date.
	 */
	private static final Object UPLOAD_LOCK = new Object();

	@Autowired
	private JdbcTemplate jdbcTemplate;

	/*
	 * WHAT: Saves one BRF REAL ESTATE Excel file for the selected reference date.
	 * WHY: This is the same entry style as the other file uploads. forceUpload replaces that date.
	 * HOW: Read the sheet, keep the good rows, skip the bad rows with a reason, then insert.
	 */
	public String uploadRealEstate(MultipartFile file, java.util.Date toDate, boolean forceUpload) throws Exception {

		if (file == null || file.isEmpty()) {
			throw new RuntimeException("Please select a valid file.");
		}
		if (toDate == null) {
			throw new RuntimeException("Reference Date is required.");
		}

		LocalDate selectedDate = toLocalDate(toDate);
		Date selectedSqlDate = Date.valueOf(selectedDate);

		DataFormatter formatter = new DataFormatter();
		List<RealEstateRow> goodRows = new ArrayList<RealEstateRow>();
		List<String> problems = new ArrayList<String>();
		int dataRows = 0;

		try (Workbook workbook = ExcelUploadHelper.openExcelWorkbook(file)) {

			if (workbook.getNumberOfSheets() == 0) {
				throw new RuntimeException("The Excel file has no sheet.");
			}

			Sheet sheet = null;
			int headerRowIndex = -1;
			int[] columnIndex = null;

			/*
			 * WHAT: Find the header row.
			 * WHY: The columns may be in any order, and the sheet name is not fixed.
			 * HOW: Use the first sheet whose top rows contain BRF_REAL_ESTATE column names.
			 */
			for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
				Sheet current = workbook.getSheetAt(s);
				int[] found = findHeader(current, formatter);
				if (found != null) {
					sheet = current;
					headerRowIndex = found[0];
					columnIndex = new int[24];
					for (int c = 0; c < 24; c++) {
						columnIndex[c] = found[c + 1];
					}
					break;
				}
			}

			if (sheet == null || columnIndex == null) {
				throw new RuntimeException(
						"This Excel is not a BRF REAL ESTATE file. The header row must use the BRF_REAL_ESTATE column names.");
			}

			for (int r = headerRowIndex + 1; r <= sheet.getLastRowNum(); r++) {
				Row excelRow = sheet.getRow(r);
				if (excelRow == null) {
					continue;
				}

				int displayRow = r + 1;
				RealEstateRow row = new RealEstateRow();
				row.excelRow = displayRow;
				List<String> rowProblems = new ArrayList<String>();
				boolean sawValue = false;

				// Column order matches the insert list below. -1 means that header was not in the file.
				row.sNo = readNumberColumn(excelRow, columnIndex[0], formatter, "S_NO", 24, 4, displayRow, rowProblems);
				row.branchName = readTextColumn(excelRow, columnIndex[1], formatter, "BRANCH_NAME", 200, displayRow, rowProblems);
				row.custId = readTextColumn(excelRow, columnIndex[2], formatter, "CUST_ID", 200, displayRow, rowProblems);
				row.acctNumber = readNumberColumn(excelRow, columnIndex[3], formatter, "ACCT_NUMBER", 24, 4, displayRow, rowProblems);
				row.acctName = readTextColumn(excelRow, columnIndex[4], formatter, "ACCT_NAME", 200, displayRow, rowProblems);
				row.outstandingBalance = readNumberColumn(excelRow, columnIndex[5], formatter, "OUTSTANDING_BALANCE", 24, 4, displayRow, rowProblems);
				row.residentialFlats = readTextColumn(excelRow, columnIndex[6], formatter, "RESIDENTIAL_FLATS", 200, displayRow, rowProblems);
				row.residentialVillas = readTextColumn(excelRow, columnIndex[7], formatter, "RESIDENTIAL_VILLAS", 200, displayRow, rowProblems);
				row.completed = readTextColumn(excelRow, columnIndex[8], formatter, "COMPLETED", 200, displayRow, rowProblems);
				row.underConstruction = readTextColumn(excelRow, columnIndex[9], formatter, "UNDER_CONSTRUCTION", 200, displayRow, rowProblems);
				row.firstHomeBuyer = readTextColumn(excelRow, columnIndex[10], formatter, "FIRSTHOME_BUYER", 200, displayRow, rowProblems);
				row.secondSubsequentHome = readTextColumn(excelRow, columnIndex[11], formatter, "SECONDSUBSEQUENT_HOME", 200, displayRow, rowProblems);
				row.commercialBuildingTower = readTextColumn(excelRow, columnIndex[12], formatter, "COMMERCIALBUILDING_TOWER", 200, displayRow, rowProblems);
				row.selfUse = readTextColumn(excelRow, columnIndex[13], formatter, "SELFUSE", 200, displayRow, rowProblems);
				row.investment = readTextColumn(excelRow, columnIndex[14], formatter, "INVESTMENT", 200, displayRow, rowProblems);
				row.dbrPercentage = readNumberColumn(excelRow, columnIndex[15], formatter, "DBR_PERCENTAGE", 24, 4, displayRow, rowProblems);
				row.reportDate = readDateColumn(excelRow, columnIndex[16], formatter, selectedSqlDate, selectedDate, displayRow, rowProblems);
				row.emirateProvided = readTextColumn(excelRow, columnIndex[17], formatter, "EMIRATE_PROVIDED", 20, displayRow, rowProblems);
				row.typeValue = readTextColumn(excelRow, columnIndex[18], formatter, "TYPE", 200, displayRow, rowProblems);
				row.stageValue = readTextColumn(excelRow, columnIndex[19], formatter, "STAGE", 200, displayRow, rowProblems);
				row.homeBuyerValue = readTextColumn(excelRow, columnIndex[20], formatter, "FIRST_SECOND_SUBSEQUENT_HOME_BUYER", 200, displayRow, rowProblems);
				row.ltvRatio = readNumberColumn(excelRow, columnIndex[21], formatter, "LTV_RATIO", 5, 2, displayRow, rowProblems);
				row.crwa = readNumberColumn(excelRow, columnIndex[22], formatter, "CRWA", 24, 4, displayRow, rowProblems);
				row.mortgageValue = readNumberColumn(excelRow, columnIndex[23], formatter, "MORTGAGE_VALUE", 24, 4, displayRow, rowProblems);

				sawValue = rowHasAnyValue(row);

				/*
				 * WHAT: A blank line at the bottom of the sheet.
				 * WHY: Excel often keeps empty rows. They are not data and they are not errors.
				 * HOW: Skip the row when every mapped cell is empty and nothing failed.
				 */
				if (!sawValue && rowProblems.isEmpty()) {
					continue;
				}

				dataRows = dataRows + 1;

				/*
				 * WHAT: YES or NO flags taken from TYPE, STAGE and the home-buyer column.
				 * WHY: Those three source values decide the flag columns. The source text itself stays as it was.
				 * HOW: Compare without case or extra spaces. An unknown value is a row error, not a wrong YES.
				 */
				if (columnIndex[18] >= 0) {
					applyType(row);
				}
				if (columnIndex[19] >= 0) {
					applyStage(row, displayRow, rowProblems);
				}
				if (columnIndex[20] >= 0) {
					applyHomeBuyer(row, displayRow, rowProblems);
				}

				if (!rowProblems.isEmpty()) {
					for (int p = 0; p < rowProblems.size(); p++) {
						problems.add(rowProblems.get(p));
					}
					continue;
				}

				/*
				 * WHAT: Skip a row that is the same account again.
				 * WHY: The same S_NO and account were being stored on two lines.
				 * HOW: Remember each S_NO and account number. The second copy is not inserted.
				 */
				String rowKey = rowIdentity(row);
				boolean alreadyAdded = false;
				for (int g = 0; g < goodRows.size(); g++) {
					if (rowIdentity(goodRows.get(g)).equals(rowKey)) {
						alreadyAdded = true;
						break;
					}
				}
				if (alreadyAdded) {
					dataRows = dataRows - 1;
					continue;
				}

				goodRows.add(row);
			}
		}

		if (dataRows == 0) {
			throw new RuntimeException("Uploaded file has no data rows.");
		}
		if (goodRows.isEmpty()) {
			throw new RuntimeException(buildResult(dataRows, 0, dataRows, problems));
		}

		/*
		 * WHAT: Stop a second load of the same reference date.
		 * WHY: The other uploads ask before they replace a date. This one does the same.
		 * HOW: Count rows for that date inside the lock, so a second click cannot insert again.
		 */
		String checkSql = "SELECT COUNT(*) FROM " + TABLE_NAME + " WHERE TRUNC(REPORT_DATE) = TRUNC(?)";
		String insertSql = "INSERT INTO " + TABLE_NAME + " ("
				+ "S_NO, BRANCH_NAME, CUST_ID, ACCT_NUMBER, ACCT_NAME, OUTSTANDING_BALANCE, "
				+ "RESIDENTIAL_FLATS, RESIDENTIAL_VILLAS, COMPLETED, UNDER_CONSTRUCTION, "
				+ "FIRSTHOME_BUYER, SECONDSUBSEQUENT_HOME, COMMERCIALBUILDING_TOWER, "
				+ "SELFUSE, INVESTMENT, DBR_PERCENTAGE, REPORT_DATE, EMIRATE_PROVIDED, "
				+ "TYPE, STAGE, FIRST_SECOND_SUBSEQUENT_HOME_BUYER, LTV_RATIO, CRWA, MORTGAGE_VALUE"
				+ ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";

		int inserted = 0;
		int failed = dataRows - goodRows.size();

		/*
		 * WHAT: Write each good row into BRF_REAL_ESTATE.
		 * WHY: One bad database row must not throw away the other good rows.
		 * HOW: The same JdbcTemplate update used by the other Excel uploads, one row at a time.
		 */
		synchronized (UPLOAD_LOCK) {
			Integer alreadyThere = jdbcTemplate.queryForObject(checkSql, Integer.class, selectedSqlDate);
			if (alreadyThere != null && alreadyThere.intValue() > 0 && !forceUpload) {
				throw new RuntimeException("already uploaded");
			}
			if (alreadyThere != null && alreadyThere.intValue() > 0 && forceUpload) {
				jdbcTemplate.update("DELETE FROM " + TABLE_NAME + " WHERE TRUNC(REPORT_DATE) = TRUNC(?)", selectedSqlDate);
			}

			for (int i = 0; i < goodRows.size(); i++) {
				RealEstateRow row = goodRows.get(i);
				try {
					jdbcTemplate.update(insertSql,
							row.sNo,
							row.branchName,
							row.custId,
							row.acctNumber,
							row.acctName,
							row.outstandingBalance,
							row.residentialFlats,
							row.residentialVillas,
							row.completed,
							row.underConstruction,
							row.firstHomeBuyer,
							row.secondSubsequentHome,
							row.commercialBuildingTower,
							row.selfUse,
							row.investment,
							row.dbrPercentage,
							row.reportDate,
							row.emirateProvided,
							row.typeValue,
							row.stageValue,
							row.homeBuyerValue,
							row.ltvRatio,
							row.crwa,
							row.mortgageValue);
					inserted = inserted + 1;
				} catch (Exception ex) {
					failed = failed + 1;
					String reason = ex.getMessage();
					if (reason == null || reason.trim().length() == 0) {
						reason = "Database did not accept this row";
					}
					problems.add("Excel row " + row.excelRow + ", column BRF_REAL_ESTATE, value '', reason: " + reason);
				}
			}
		}

		if (inserted == 0) {
			throw new RuntimeException(buildResult(dataRows, 0, failed, problems));
		}

		return buildResult(dataRows, inserted, failed, problems);
	}

	/*
	 * WHAT: The header row and the Excel column number for each database column.
	 * WHY: A moved column must still land in the right database column.
	 * HOW: Look at the first 30 rows. Keep the row that matches the most column names.
	 *      The returned array is header row, then 24 column numbers. -1 means the column is not in the file.
	 */
	private int[] findHeader(Sheet sheet, DataFormatter formatter) {
		int lastLook = sheet.getLastRowNum();
		if (lastLook > 30) {
			lastLook = 30;
		}

		int bestRow = -1;
		int bestCount = 0;
		int[] bestColumns = null;

		for (int r = 0; r <= lastLook; r++) {
			Row row = sheet.getRow(r);
			if (row == null) {
				continue;
			}

			int[] columns = new int[24];
			for (int i = 0; i < columns.length; i++) {
				columns[i] = -1;
			}
			int count = 0;
			int lastCell = row.getLastCellNum();
			for (int c = 0; c < lastCell; c++) {
				String text = plainText(row.getCell(c), formatter);
				String columnName = columnNameFromHeader(text);
				int position = columnPosition(columnName);
				if (position >= 0 && columns[position] < 0) {
					columns[position] = c;
					count = count + 1;
				}
			}

			if (count > bestCount) {
				bestCount = count;
				bestRow = r;
				bestColumns = columns;
			}
		}

		// Two matching names avoids treating a title word such as TYPE as the header.
		if (bestRow < 0 || bestColumns == null || bestCount < 2) {
			return null;
		}

		int[] found = new int[25];
		found[0] = bestRow;
		for (int i = 0; i < 24; i++) {
			found[i + 1] = bestColumns[i];
		}
		return found;
	}

	/*
	 * WHAT: Turns a header into the Oracle column name.
	 * WHY: Excel headers may be upper, lower, or mixed, and may have extra spaces.
	 * HOW: Drop spaces, underscores, hyphens and dots, then compare the letters.
	 */
	private String columnNameFromHeader(String header) {
		if (header == null) {
			return null;
		}
		String key = "";
		String upper = header.trim().toUpperCase(Locale.ENGLISH);
		for (int i = 0; i < upper.length(); i++) {
			char ch = upper.charAt(i);
			if (ch != ' ' && ch != '_' && ch != '-' && ch != '.' && ch != '/' && ch != '\\') {
				key = key + ch;
			}
		}
		if (key.length() == 0) {
			return null;
		}
		if (key.equals("SNO")) {
			return "S_NO";
		}
		if (key.equals("BRANCHNAME")) {
			return "BRANCH_NAME";
		}
		if (key.equals("CUSTID")) {
			return "CUST_ID";
		}
		if (key.equals("ACCTNUMBER")) {
			return "ACCT_NUMBER";
		}
		if (key.equals("ACCTNAME")) {
			return "ACCT_NAME";
		}
		if (key.equals("OUTSTANDINGBALANCE")) {
			return "OUTSTANDING_BALANCE";
		}
		if (key.equals("RESIDENTIALFLATS")) {
			return "RESIDENTIAL_FLATS";
		}
		if (key.equals("RESIDENTIALVILLAS")) {
			return "RESIDENTIAL_VILLAS";
		}
		if (key.equals("COMPLETED")) {
			return "COMPLETED";
		}
		if (key.equals("UNDERCONSTRUCTION")) {
			return "UNDER_CONSTRUCTION";
		}
		if (key.equals("FIRSTHOMEBUYER")) {
			return "FIRSTHOME_BUYER";
		}
		if (key.equals("SECONDSUBSEQUENTHOME")) {
			return "SECONDSUBSEQUENT_HOME";
		}
		if (key.equals("COMMERCIALBUILDINGTOWER")) {
			return "COMMERCIALBUILDING_TOWER";
		}
		if (key.equals("SELFUSE")) {
			return "SELFUSE";
		}
		if (key.equals("INVESTMENT")) {
			return "INVESTMENT";
		}
		if (key.equals("DBRPERCENTAGE")) {
			return "DBR_PERCENTAGE";
		}
		if (key.equals("REPORTDATE")) {
			return "REPORT_DATE";
		}
		if (key.equals("EMIRATEPROVIDED")) {
			return "EMIRATE_PROVIDED";
		}
		if (key.equals("TYPE")) {
			return "TYPE";
		}
		if (key.equals("STAGE")) {
			return "STAGE";
		}
		if (key.equals("FIRSTSECONDSUBSEQUENTHOMEBUYER")) {
			return "FIRST_SECOND_SUBSEQUENT_HOME_BUYER";
		}
		if (key.equals("LTVRATIO")) {
			return "LTV_RATIO";
		}
		if (key.equals("CRWA")) {
			return "CRWA";
		}
		if (key.equals("MORTGAGEVALUE")) {
			return "MORTGAGE_VALUE";
		}
		return null;
	}

	/*
	 * WHAT: The insert position of one database column.
	 * WHY: The header finder and the insert list must use the same order.
	 * HOW: Return 0 to 23, or -1 when the name is not one of the 24 columns.
	 */
	private int columnPosition(String columnName) {
		if (columnName == null) {
			return -1;
		}
		if (columnName.equals("S_NO")) {
			return 0;
		}
		if (columnName.equals("BRANCH_NAME")) {
			return 1;
		}
		if (columnName.equals("CUST_ID")) {
			return 2;
		}
		if (columnName.equals("ACCT_NUMBER")) {
			return 3;
		}
		if (columnName.equals("ACCT_NAME")) {
			return 4;
		}
		if (columnName.equals("OUTSTANDING_BALANCE")) {
			return 5;
		}
		if (columnName.equals("RESIDENTIAL_FLATS")) {
			return 6;
		}
		if (columnName.equals("RESIDENTIAL_VILLAS")) {
			return 7;
		}
		if (columnName.equals("COMPLETED")) {
			return 8;
		}
		if (columnName.equals("UNDER_CONSTRUCTION")) {
			return 9;
		}
		if (columnName.equals("FIRSTHOME_BUYER")) {
			return 10;
		}
		if (columnName.equals("SECONDSUBSEQUENT_HOME")) {
			return 11;
		}
		if (columnName.equals("COMMERCIALBUILDING_TOWER")) {
			return 12;
		}
		if (columnName.equals("SELFUSE")) {
			return 13;
		}
		if (columnName.equals("INVESTMENT")) {
			return 14;
		}
		if (columnName.equals("DBR_PERCENTAGE")) {
			return 15;
		}
		if (columnName.equals("REPORT_DATE")) {
			return 16;
		}
		if (columnName.equals("EMIRATE_PROVIDED")) {
			return 17;
		}
		if (columnName.equals("TYPE")) {
			return 18;
		}
		if (columnName.equals("STAGE")) {
			return 19;
		}
		if (columnName.equals("FIRST_SECOND_SUBSEQUENT_HOME_BUYER")) {
			return 20;
		}
		if (columnName.equals("LTV_RATIO")) {
			return 21;
		}
		if (columnName.equals("CRWA")) {
			return 22;
		}
		if (columnName.equals("MORTGAGE_VALUE")) {
			return 23;
		}
		return -1;
	}

	/*
	 * WHAT: Text from one Excel cell, kept as text.
	 * WHY: Customer Id and the other VARCHAR2 columns must keep leading zeros and must not become numbers.
	 * HOW: A text cell is copied as typed. A number cell is only the displayed characters, still stored as text.
	 */
	private String readTextColumn(Row excelRow, int columnIndex, DataFormatter formatter, String columnName,
			int maxLength, int displayRow, List<String> rowProblems) {
		if (columnIndex < 0) {
			return null;
		}
		Cell cell = excelRow.getCell(columnIndex);
		String shown = shownText(cell, formatter);
		if (isExcelError(cell)) {
			rowProblems.add(problemLine(displayRow, columnName, shown, "Unexpected Excel cell value"));
			return null;
		}
		String text = plainText(cell, formatter);
		if (text == null) {
			return null;
		}
		if (text.length() > maxLength) {
			rowProblems.add(problemLine(displayRow, columnName, shown,
					"Value is longer than " + maxLength + " characters"));
			return null;
		}
		return text;
	}

	/*
	 * WHAT: A number from one Excel cell.
	 * WHY: Oracle NUMBER columns cannot take commas or text, and a too-large value must not be cut down.
	 * HOW: Remove comma formatting, then check the digits against the column precision and scale.
	 *      LTV_RATIO is a percentage, so 42.88% is stored as 42.88 and 46.55% is stored as 46.55.
	 */
	private BigDecimal readNumberColumn(Row excelRow, int columnIndex, DataFormatter formatter, String columnName,
			int precision, int scale, int displayRow, List<String> rowProblems) {
		if (columnIndex < 0) {
			return null;
		}
		Cell cell = excelRow.getCell(columnIndex);
		String shown = shownText(cell, formatter);
		if (cell == null || isBlank(cell, formatter)) {
			return null;
		}
		if (isExcelError(cell)) {
			rowProblems.add(problemLine(displayRow, columnName, shown, "Unexpected Excel cell value"));
			return null;
		}

		int cellType = cell.getCellType();
		if (cellType == Cell.CELL_TYPE_FORMULA) {
			cellType = cell.getCachedFormulaResultType();
		}
		if (cellType == Cell.CELL_TYPE_BOOLEAN) {
			rowProblems.add(problemLine(displayRow, columnName, shown, "Unexpected Excel cell type"));
			return null;
		}
		if (cellType == Cell.CELL_TYPE_NUMERIC && DateUtil.isCellDateFormatted(cell)) {
			rowProblems.add(problemLine(displayRow, columnName, shown, "A date was found in a number column"));
			return null;
		}

		/*
		 * WHAT: Tells whether this LTV cell is a percentage.
		 * WHY: Excel keeps 42.88% as 0.4288, but the table should keep 42.88.
		 * HOW: Look for a % sign in the cell text or in the Excel number format.
		 */
		boolean ltvRatio = "LTV_RATIO".equals(columnName);
		boolean textHasPercent = shown != null && shown.indexOf('%') >= 0;
		boolean formatHasPercent = false;
		if (ltvRatio && cell.getCellStyle() != null && cell.getCellStyle().getDataFormatString() != null
				&& cell.getCellStyle().getDataFormatString().indexOf('%') >= 0) {
			formatHasPercent = true;
		}

		String raw = shown;
		if (raw == null) {
			raw = "";
		}
		String clean = "";
		for (int i = 0; i < raw.length(); i++) {
			char ch = raw.charAt(i);
			if (ch == ',' || ch == ' ' || (ltvRatio && ch == '%')) {
				continue;
			}
			clean = clean + ch;
		}
		if (clean.length() == 0 || clean.equals("-") || clean.equals("—")) {
			return null;
		}

		BigDecimal number;
		try {
			number = new BigDecimal(clean);
		} catch (NumberFormatException ex) {
			rowProblems.add(problemLine(displayRow, columnName, shown, "Invalid number"));
			return null;
		}

		/*
		 * WHAT: Turn an Excel percentage fraction into the percentage number.
		 * WHY: A percent format with no % in the text is still 0.4288, which should become 42.88.
		 * HOW: Multiply by 100 only in that case. 42.88% already has the percent number in the text.
		 */
		if (ltvRatio && formatHasPercent && !textHasPercent) {
			number = number.multiply(new BigDecimal("100"));
		}
		if (ltvRatio && (textHasPercent || formatHasPercent)) {
			number = number.setScale(2, RoundingMode.HALF_UP);
		}

		String sizeProblem = numberSizeProblem(number, precision, scale);
		if (sizeProblem != null) {
			rowProblems.add(problemLine(displayRow, columnName, shown, sizeProblem));
			return null;
		}
		return number;
	}

	/*
	 * WHAT: The report date for this row.
	 * WHY: Oracle must receive a real date, not a text date, so ORA-01858 does not happen.
	 * HOW: Read an Excel date or text in DD-MM-YYYY. A blank cell, or a file with no REPORT_DATE column,
	 *      uses the reference date chosen on the File Upload screen so the rows stay with that date.
	 */
	private Date readDateColumn(Row excelRow, int columnIndex, DataFormatter formatter, Date selectedSqlDate,
			LocalDate selectedDate, int displayRow, List<String> rowProblems) {
		if (columnIndex < 0) {
			return selectedSqlDate;
		}
		Cell cell = excelRow.getCell(columnIndex);
		String shown = shownText(cell, formatter);
		if (cell == null || isBlank(cell, formatter)) {
			return selectedSqlDate;
		}
		if (isExcelError(cell)) {
			rowProblems.add(problemLine(displayRow, "REPORT_DATE", shown, "Unexpected Excel cell value"));
			return null;
		}

		LocalDate parsed = null;
		int cellType = cell.getCellType();
		if (cellType == Cell.CELL_TYPE_FORMULA) {
			cellType = cell.getCachedFormulaResultType();
		}

		if (cellType == Cell.CELL_TYPE_NUMERIC) {
			double serial = cell.getNumericCellValue();
			if (DateUtil.isCellDateFormatted(cell) || (serial > 20000 && serial < 80000)) {
				Calendar calendar = DateUtil.getJavaCalendar(serial, false);
				if (calendar != null) {
					parsed = LocalDate.of(calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1,
							calendar.get(Calendar.DAY_OF_MONTH));
				}
			}
		}

		if (parsed == null) {
			parsed = parseDateText(shown);
		}
		if (parsed == null) {
			rowProblems.add(problemLine(displayRow, "REPORT_DATE", shown,
					"Invalid date. Use an Excel date or DD-MM-YYYY"));
			return null;
		}
		if (!parsed.equals(selectedDate)) {
			rowProblems.add(problemLine(displayRow, "REPORT_DATE", shown,
					"Report date does not match the selected reference date"));
			return null;
		}
		return Date.valueOf(parsed);
	}

	/*
	 * WHAT: YES or NO for flats, villas and commercial buildings.
	 * WHY: TYPE says which property it is. The original TYPE text is still stored.
	 * HOW: Residential Flats, Residential Villas, or Commercial Buildings/Towers set one column to YES.
	 *      Any other TYPE, including a blank one, sets all three columns to NO and the row is still saved.
	 */
	private void applyType(RealEstateRow row) {
		String key = labelKey(row.typeValue);
		if (key.equals("RESIDENTIALFLATS")) {
			row.residentialFlats = "YES";
			row.residentialVillas = "NO";
			row.commercialBuildingTower = "NO";
			return;
		}
		if (key.equals("RESIDENTIALVILLAS")) {
			row.residentialFlats = "NO";
			row.residentialVillas = "YES";
			row.commercialBuildingTower = "NO";
			return;
		}
		if (key.equals("COMMERCIALBUILDINGS/TOWERS") || key.equals("COMMERCIALBUILDING/TOWERS")
				|| key.equals("COMMERCIALBUILDINGS/TOWER") || key.equals("COMMERCIALBUILDING/TOWER")) {
			row.residentialFlats = "NO";
			row.residentialVillas = "NO";
			row.commercialBuildingTower = "YES";
			return;
		}
		row.residentialFlats = "NO";
		row.residentialVillas = "NO";
		row.commercialBuildingTower = "NO";
	}

	/*
	 * WHAT: YES or NO for completed and under construction.
	 * WHY: STAGE says which one is true. The original STAGE text is kept.
	 * HOW: Completed sets COMPLETED to YES. Under Construction sets UNDER_CONSTRUCTION to YES.
	 */
	private void applyStage(RealEstateRow row, int displayRow, List<String> rowProblems) {
		String key = labelKey(row.stageValue);
		if (key.length() == 0) {
			rowProblems.add(problemLine(displayRow, "STAGE", "", "STAGE is empty"));
			return;
		}
		if (key.equals("COMPLETED")) {
			row.completed = "YES";
			row.underConstruction = "NO";
			return;
		}
		if (key.equals("UNDERCONSTRUCTION")) {
			row.completed = "NO";
			row.underConstruction = "YES";
			return;
		}
		rowProblems.add(problemLine(displayRow, "STAGE", row.stageValue,
				"STAGE is not Completed or Under Construction"));
	}

	/*
	 * WHAT: YES or NO for first home and second or subsequent home.
	 * WHY: One buyer column drives the two flag columns. The original text is kept.
	 * HOW: First Home, or Second/Subsequent Home. Spaces and capital letters do not matter.
	 */
	private void applyHomeBuyer(RealEstateRow row, int displayRow, List<String> rowProblems) {
		String key = labelKey(row.homeBuyerValue);
		if (key.length() == 0) {
			rowProblems.add(problemLine(displayRow, "FIRST_SECOND_SUBSEQUENT_HOME_BUYER", "",
					"FIRST_SECOND_SUBSEQUENT_HOME_BUYER is empty"));
			return;
		}
		if (key.equals("FIRSTHOME")) {
			row.firstHomeBuyer = "YES";
			row.secondSubsequentHome = "NO";
			return;
		}
		if (key.equals("SECOND/SUBSEQUENTHOME") || key.equals("SECONDSUBSEQUENTHOME")) {
			row.firstHomeBuyer = "NO";
			row.secondSubsequentHome = "YES";
			return;
		}
		rowProblems.add(problemLine(displayRow, "FIRST_SECOND_SUBSEQUENT_HOME_BUYER", row.homeBuyerValue,
				"Value is not First Home or Second/Subsequent Home"));
	}

	/*
	 * WHAT: A short key for TYPE, STAGE and the home-buyer text.
	 * WHY: The file may use different capital letters, extra spaces, or spaces around a slash.
	 * HOW: Make it upper case and remove spaces. The slash in Second/Subsequent Home stays.
	 */
	private String labelKey(String value) {
		if (value == null) {
			return "";
		}
		String upper = value.trim().toUpperCase(Locale.ENGLISH);
		String key = "";
		boolean lastWasSpace = false;
		for (int i = 0; i < upper.length(); i++) {
			char ch = upper.charAt(i);
			if (ch == '-' || ch == '_') {
				ch = ' ';
			}
			if (ch == ' ') {
				lastWasSpace = true;
				continue;
			}
			if (ch == '/' ) {
				key = key + "/";
				lastWasSpace = false;
				continue;
			}
			if (lastWasSpace) {
				lastWasSpace = false;
			}
			key = key + ch;
		}
		return key;
	}

	/*
	 * WHAT: Says if a number is too big for the Oracle column.
	 * WHY: The value must not be rounded or cut just to make the insert work.
	 * HOW: Count digits before and after the decimal point and compare with precision and scale.
	 */
	private String numberSizeProblem(BigDecimal number, int precision, int scale) {
		BigDecimal check = number.stripTrailingZeros();
		if (check.scale() < 0) {
			check = check.setScale(0);
		}
		if (check.scale() > scale) {
			return "Has more than " + scale + " decimal places. The value was not rounded";
		}
		int integerDigits = check.precision() - check.scale();
		if (integerDigits < 0) {
			integerDigits = 0;
		}
		int allowedIntegers = precision - scale;
		if (integerDigits > allowedIntegers) {
			return "Does not fit NUMBER(" + precision + "," + scale + "). The value was not cut down";
		}
		return null;
	}

	private String plainText(Cell cell, DataFormatter formatter) {
		if (cell == null) {
			return null;
		}
		int cellType = cell.getCellType();
		if (cellType == Cell.CELL_TYPE_FORMULA) {
			cellType = cell.getCachedFormulaResultType();
		}
		if (cellType == Cell.CELL_TYPE_BLANK || cellType == Cell.CELL_TYPE_ERROR) {
			return null;
		}
		String value;
		if (cellType == Cell.CELL_TYPE_STRING) {
			value = cell.getStringCellValue();
		} else if (cellType == Cell.CELL_TYPE_NUMERIC && !DateUtil.isCellDateFormatted(cell)) {
			value = formatter.formatCellValue(cell);
			if (value != null) {
				String clean = "";
				for (int i = 0; i < value.length(); i++) {
					char ch = value.charAt(i);
					if (ch != ',') {
						clean = clean + ch;
					}
				}
				value = clean;
			}
		} else {
			value = formatter.formatCellValue(cell);
		}
		if (value == null) {
			return null;
		}
		value = value.trim();
		if (value.length() == 0) {
			return null;
		}
		return value;
	}

	private String shownText(Cell cell, DataFormatter formatter) {
		if (cell == null) {
			return "";
		}
		try {
			String shown = formatter.formatCellValue(cell);
			if (shown == null) {
				return "";
			}
			return shown.trim();
		} catch (Exception ex) {
			return "";
		}
	}

	private boolean isBlank(Cell cell, DataFormatter formatter) {
		if (cell == null) {
			return true;
		}
		if (cell.getCellType() == Cell.CELL_TYPE_BLANK) {
			return true;
		}
		String shown = shownText(cell, formatter);
		return shown.length() == 0;
	}

	private boolean isExcelError(Cell cell) {
		if (cell == null) {
			return false;
		}
		int cellType = cell.getCellType();
		if (cellType == Cell.CELL_TYPE_FORMULA) {
			cellType = cell.getCachedFormulaResultType();
		}
		return cellType == Cell.CELL_TYPE_ERROR;
	}

	/*
	 * WHAT: A short name for one account row.
	 * WHY: The same account must be inserted once, even when the sheet repeats it.
	 * HOW: Join the serial number, account number and customer id.
	 */
	private String rowIdentity(RealEstateRow row) {
		String key = "";
		if (row.sNo != null) {
			key = row.sNo.stripTrailingZeros().toPlainString();
		}
		key = key + "|";
		if (row.acctNumber != null) {
			key = key + row.acctNumber.stripTrailingZeros().toPlainString();
		}
		key = key + "|";
		if (row.custId != null) {
			key = key + row.custId.trim();
		}
		if (key.equals("||")) {
			key = "ROW" + row.excelRow;
		}
		return key;
	}

	private boolean rowHasAnyValue(RealEstateRow row) {
		if (row.sNo != null || row.acctNumber != null || row.outstandingBalance != null || row.dbrPercentage != null
				|| row.ltvRatio != null || row.crwa != null || row.mortgageValue != null) {
			return true;
		}
		if (row.branchName != null || row.custId != null || row.acctName != null || row.residentialFlats != null
				|| row.residentialVillas != null || row.completed != null || row.underConstruction != null
				|| row.firstHomeBuyer != null || row.secondSubsequentHome != null || row.commercialBuildingTower != null
				|| row.selfUse != null || row.investment != null || row.emirateProvided != null || row.typeValue != null
				|| row.stageValue != null || row.homeBuyerValue != null) {
			return true;
		}
		return false;
	}

	private LocalDate parseDateText(String text) {
		if (text == null) {
			return null;
		}
		String value = text.trim();
		if (value.length() == 0) {
			return null;
		}
		int space = value.indexOf(' ');
		if (space > 0) {
			value = value.substring(0, space).trim();
		}
		String[] patterns = new String[] { "dd-MM-yyyy", "d-M-yyyy", "dd/MM/yyyy", "d/M/yyyy" };
		for (int i = 0; i < patterns.length; i++) {
			try {
				return LocalDate.parse(value, DateTimeFormatter.ofPattern(patterns[i]));
			} catch (Exception ignore) {
				// Try the next date pattern.
			}
		}
		return null;
	}

	private LocalDate toLocalDate(java.util.Date date) {
		Calendar calendar = Calendar.getInstance();
		calendar.setTime(date);
		return LocalDate.of(calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1,
				calendar.get(Calendar.DAY_OF_MONTH));
	}

	private String problemLine(int excelRow, String columnName, String value, String reason) {
		String shown = value;
		if (shown == null) {
			shown = "";
		}
		return "Excel row " + excelRow + ", column " + columnName + ", value '" + shown + "', reason: " + reason;
	}

	/*
	 * WHAT: The message shown after upload.
	 * WHY: The screen and the upload monitor read Total rows, Inserted rows and Failed rows.
	 * HOW: Put the counts first, then the first row errors. A very long list is cut so the screen stays readable.
	 */
	private String buildResult(int total, int inserted, int failed, List<String> problems) {
		String message = "Total rows processed: " + total + ". Inserted rows: " + inserted + ". Failed rows: " + failed
				+ ".";
		if (problems == null || problems.isEmpty()) {
			return message;
		}
		int show = problems.size();
		if (show > 20) {
			show = 20;
		}
		for (int i = 0; i < show; i++) {
			message = message + " " + problems.get(i) + ".";
		}
		if (problems.size() > show) {
			message = message + " And " + (problems.size() - show) + " more row errors.";
		}
		return message;
	}

	/*
	 * WHAT: One Excel row after it has been checked.
	 * WHY: The insert needs every column in one place.
	 * HOW: Text stays text, numbers stay BigDecimal, and the date is a SQL date.
	 */
	private static class RealEstateRow {
		private int excelRow;
		private BigDecimal sNo;
		private String branchName;
		private String custId;
		private BigDecimal acctNumber;
		private String acctName;
		private BigDecimal outstandingBalance;
		private String residentialFlats;
		private String residentialVillas;
		private String completed;
		private String underConstruction;
		private String firstHomeBuyer;
		private String secondSubsequentHome;
		private String commercialBuildingTower;
		private String selfUse;
		private String investment;
		private BigDecimal dbrPercentage;
		private Date reportDate;
		private String emirateProvided;
		private String typeValue;
		private String stageValue;
		private String homeBuyerValue;
		private BigDecimal ltvRatio;
		private BigDecimal crwa;
		private BigDecimal mortgageValue;
	}
}
