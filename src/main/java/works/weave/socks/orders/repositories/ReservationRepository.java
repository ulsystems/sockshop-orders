package works.weave.socks.orders.repositories;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.rest.core.annotation.RepositoryRestResource;
import org.springframework.data.rest.core.annotation.RestResource;
import works.weave.socks.orders.entities.Reservation;
import works.weave.socks.orders.entities.ReservationStatus;

import java.util.List;

@RepositoryRestResource(collectionResourceRel = "reservation", path = "reservations")
public interface ReservationRepository extends MongoRepository<Reservation, String> {
    @RestResource(path = "customerId")
    List<Reservation> findByCustomerId(@Param("custId") String id);

    List<Reservation> findByStatus(ReservationStatus status);
}
