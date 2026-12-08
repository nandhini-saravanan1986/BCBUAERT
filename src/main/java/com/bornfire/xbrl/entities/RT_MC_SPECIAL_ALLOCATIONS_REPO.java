package com.bornfire.xbrl.entities;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface RT_MC_SPECIAL_ALLOCATIONS_REPO extends JpaRepository<RT_MC_SPECIAL_ALLOCATIONS_ENTITY, String> {

	List<RT_MC_SPECIAL_ALLOCATIONS_ENTITY> findByFormMode(String formMode);

	List<RT_MC_SPECIAL_ALLOCATIONS_ENTITY> findByFormModeAndPopupEnabled(String formMode, String popupEnabled);

	RT_MC_SPECIAL_ALLOCATIONS_ENTITY findByFormModeAndTargetTypeAndTargetKey(String formMode, String targetType,
			String targetKey);
}
