package com.dropflow.echangesservice.service;

import com.dropflow.echangesservice.dto.ApproveRequest;
import com.dropflow.echangesservice.dto.CancelRequest;
import com.dropflow.echangesservice.dto.CreateExchangeRequest;
import com.dropflow.echangesservice.dto.ExchangeResponse;
import com.dropflow.echangesservice.dto.ExchangeStatusResponse;
import com.dropflow.echangesservice.dto.InspectionRequest;
import com.dropflow.echangesservice.dto.RejectRequest;
import com.dropflow.echangesservice.dto.UpdateExchangeRequest;
import com.dropflow.echangesservice.entity.enums.ExchangeStatus;

import java.util.List;

public interface ExchangeService {

    ExchangeResponse create(CreateExchangeRequest request);

    List<ExchangeResponse> findAll(ExchangeStatus status, String orderId, String merchantId);

    ExchangeResponse findById(Long id);

    ExchangeResponse update(Long id, UpdateExchangeRequest request);

    void delete(Long id);

    ExchangeStatusResponse inspect(Long id, InspectionRequest request);

    ExchangeStatusResponse approve(Long id, ApproveRequest request);

    ExchangeStatusResponse reject(Long id, RejectRequest request);

    ExchangeStatusResponse cancel(Long id, CancelRequest request);
}
