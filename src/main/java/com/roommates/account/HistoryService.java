package com.roommates.account;

import com.roommates.account.dto.HistoryResponse;
import com.roommates.common.web.PageQuery;

public interface HistoryService {
    HistoryResponse find(Long userId, PageQuery page);
}
