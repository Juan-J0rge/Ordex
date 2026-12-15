package com.ordex.exception;

import jakarta.persistence.OptimisticLockException;
import jakarta.transaction.RollbackException;
import jakarta.ws.rs.core.Response.Status;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.RestResponse;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/** Traduz exceções de negócio em respostas HTTP padronizadas. */
public class ApiExceptionMappers {

    private static final Logger LOG = Logger.getLogger(ApiExceptionMappers.class);

    @ServerExceptionMapper
    public RestResponse<ErrorResponse> notFound(OrderNotFoundException e) {
        return build(Status.NOT_FOUND, e.getMessage());
    }

    @ServerExceptionMapper
    public RestResponse<ErrorResponse> invalidTransition(InvalidStatusTransitionException e) {
        return build(Status.CONFLICT, e.getMessage());
    }

    @ServerExceptionMapper
    public RestResponse<ErrorResponse> conflict(ConflictException e) {
        return build(Status.CONFLICT, e.getMessage());
    }

    @ServerExceptionMapper
    public RestResponse<ErrorResponse> optimisticLock(OptimisticLockException e) {
        return build(Status.CONFLICT, "O pedido foi modificado por outra operação. Tente novamente.");
    }

    @ServerExceptionMapper
    public RestResponse<ErrorResponse> rollback(RollbackException e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof OptimisticLockException) {
                return build(Status.CONFLICT, "O pedido foi modificado por outra operação. Tente novamente.");
            }
        }
        LOG.error("Falha ao confirmar transação", e);
        return build(Status.INTERNAL_SERVER_ERROR, "Erro interno ao persistir os dados.");
    }

    private RestResponse<ErrorResponse> build(Status status, String message) {
        return RestResponse.status(status, ErrorResponse.of(status.getStatusCode(), status.getReasonPhrase(), message));
    }
}
