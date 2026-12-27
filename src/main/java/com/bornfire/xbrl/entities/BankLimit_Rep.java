package com.bornfire.xbrl.entities;

import java.util.Date;
import java.util.List;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface BankLimit_Rep extends CrudRepository<BankLimit_Entity,String>{
	
	@Query(
			  value = "SELECT * FROM MIS_BANK_LIMITS " +
			          "WHERE TRUNC(REPORT_DATE) = TRUNC(:reportDate) and TOTAL_EXPOSURE <> 0 " +
			          "ORDER BY S_NO",
			  nativeQuery = true
			)
	List<BankLimit_Entity> getalllist(@Param("reportDate") Date reportDate);

	@Query(value = "select * from MIS_BANK_LIMITS WHERE REPORT_DATE=?1 ORDER BY BANK_NAME desc", nativeQuery = true)
	List<BankLimit_Entity> getalllists(Date REPORT_DATE);
	
	@Query(value = "SELECT * FROM MIS_BANK_LIMITS a "
			+ "WHERE a.REPORT_DATE = (SELECT MAX(REPORT_DATE) FROM MIS_BANK_LIMITS) "
			+ "AND a.S_NO = (SELECT MIN(b.S_NO) FROM MIS_BANK_LIMITS b "
			+ "WHERE b.REPORT_DATE = a.REPORT_DATE AND b.BANK_NAME = a.BANK_NAME) "
			+ "ORDER BY a.BANK_NAME", nativeQuery = true)
	List<BankLimit_Entity> getallbanknamemaxdate();

	// What: Fetches every unique bank name present in MIS_BANK_LIMITS across all report dates.
	// Why: If only Money Market is updated on a newer date, banks from earlier full-update dates must still appear in the dropdown.
	// How: Select DISTINCT non-null BANK_NAME values from MIS_BANK_LIMITS sorted alphabetically.
	@Query(value = "SELECT DISTINCT BANK_NAME FROM MIS_BANK_LIMITS "
			+ "WHERE BANK_NAME IS NOT NULL "
			+ "ORDER BY BANK_NAME ASC", nativeQuery = true)
	List<String> getAllDistinctBankNames();

	// What: Fetches all historical rows for one selected bank from newest report date to oldest.
	// Why: Money Market, Trade Finance, and Settlement may each have their latest data on different dates.
	// How: Filter by TRIM(BANK_NAME), pick one row per date using MIN(S_NO), and sort by TRUNC(REPORT_DATE) DESC.
	@Query(value = "SELECT * FROM MIS_BANK_LIMITS a "
			+ "WHERE TRIM(a.BANK_NAME) = TRIM(:bankName) "
			+ "AND a.S_NO = (SELECT MIN(b.S_NO) FROM MIS_BANK_LIMITS b "
			+ "WHERE TRUNC(b.REPORT_DATE) = TRUNC(a.REPORT_DATE) AND TRIM(b.BANK_NAME) = TRIM(a.BANK_NAME)) "
			+ "ORDER BY TRUNC(a.REPORT_DATE) DESC", nativeQuery = true)
	List<BankLimit_Entity> getBankHistoryByName(@Param("bankName") String bankName);

	// What: Finds the latest report date where Money Market exposure was updated.
	// Why: Identifies the most recent date on which Money Market data actually exists.
	// How: Take MAX(TRUNC(REPORT_DATE)) across rows with Money Market exposure greater than zero.
	@Query(value = "SELECT MAX(TRUNC(REPORT_DATE)) FROM MIS_BANK_LIMITS "
			+ "WHERE NVL(MONEY_MARKET_EXPOSURE, 0) > 0", nativeQuery = true)
	Date getLastMoneyMarketDate();

	// What: Finds the latest report date where Trade Finance exposure was updated.
	// Why: When only Money Market runs daily, Trade Finance must fall back to its last existing update date.
	// How: Take MAX(TRUNC(REPORT_DATE)) across rows with Trade Finance exposure greater than zero.
	@Query(value = "SELECT MAX(TRUNC(REPORT_DATE)) FROM MIS_BANK_LIMITS "
			+ "WHERE NVL(TRADE_FINANCE_EXPOSURE, 0) > 0", nativeQuery = true)
	Date getLastTradeFinanceDate();

	// What: Finds the latest report date where Settlement exposure was updated.
	// Why: When only Money Market runs daily, Settlement Limit must fall back to its last existing update date.
	// How: Take MAX(TRUNC(REPORT_DATE)) across rows with Settlement exposure greater than zero.
	@Query(value = "SELECT MAX(TRUNC(REPORT_DATE)) FROM MIS_BANK_LIMITS "
			+ "WHERE NVL(SETTLEMENT_EXPOSURE, 0) > 0", nativeQuery = true)
	Date getLastSettlementDate();
	
}