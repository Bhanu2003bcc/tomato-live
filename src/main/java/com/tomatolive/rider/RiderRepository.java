package com.tomatolive.rider;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface RiderRepository extends JpaRepository<Rider, UUID> {
}
