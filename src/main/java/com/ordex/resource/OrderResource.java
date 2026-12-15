package com.ordex.resource;

import com.ordex.domain.OrderStatus;
import com.ordex.dto.*;
import com.ordex.service.OrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/orders")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Orders", description = "Gerenciamento de pedidos")
public class OrderResource {

    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 100;

    private final OrderService service;

    public OrderResource(OrderService service) {
        this.service = service;
    }

    @POST
    @Operation(summary = "Cria um pedido",
            description = "Com o header Idempotency-Key, repetir a requisição devolve o pedido original (200) em vez de criar outro.")
    public Response create(@Valid CreateOrderRequest request,
                           @Parameter(description = "Chave de idempotência (até 100 caracteres)")
                           @HeaderParam("Idempotency-Key") String idempotencyKey,
                           @Context UriInfo uriInfo) {
        CreateResult result = service.create(request, normalizeKey(idempotencyKey));
        if (!result.created()) {
            return Response.ok(result.order()).build();
        }
        URI location = uriInfo.getAbsolutePathBuilder().path(result.order().id().toString()).build();
        return Response.created(location).entity(result.order()).build();
    }

    @GET
    @Path("/{id}")
    @Operation(summary = "Consulta um pedido por ID (com cache Redis)")
    public OrderResponse get(@PathParam("id") UUID id) {
        return service.findById(id);
    }

    @GET
    @Operation(summary = "Lista pedidos com paginação e filtro opcional por status")
    public PageResponse<OrderResponse> list(@QueryParam("status") OrderStatus status,
                                            @QueryParam("page") @DefaultValue("0") @Min(0) int page,
                                            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(100) int size) {
        return service.list(status, page, size);
    }

    @PATCH
    @Path("/{id}/status")
    @Operation(summary = "Atualiza o status respeitando a máquina de estados (409 se a transição for inválida)")
    public OrderResponse updateStatus(@PathParam("id") UUID id, @Valid UpdateStatusRequest request) {
        return service.updateStatus(id, request.status());
    }

    @POST
    @Path("/{id}/cancel")
    @Operation(summary = "Cancela um pedido (permitido em PENDING, PROCESSING e CONFIRMED)")
    public OrderResponse cancel(@PathParam("id") UUID id) {
        return service.cancel(id);
    }

    private String normalizeKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String trimmed = key.trim();
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new BadRequestException("Idempotency-Key excede " + MAX_IDEMPOTENCY_KEY_LENGTH + " caracteres");
        }
        return trimmed;
    }
}
