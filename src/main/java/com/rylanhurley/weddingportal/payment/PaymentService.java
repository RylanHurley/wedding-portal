package com.rylanhurley.weddingportal.payment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.PortalProperties;
import com.rylanhurley.weddingportal.wedding.NotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** A record of what is due and what arrived. No money moves through the portal. */
@Service
public class PaymentService {

	private final JdbcClient jdbc;
	private final PortalProperties portal;

	PaymentService(JdbcClient jdbc, PortalProperties portal) {
		this.jdbc = jdbc;
		this.portal = portal;
	}

	public List<Payment> of(UUID weddingId) {
		return jdbc.sql("""
				select id, title, amount, due_date, received_on from payment where wedding_id = :wedding
				order by due_date nulls last, title
				""").param("wedding", weddingId).query(Payment.class).list();
	}

	public void add(UUID weddingId, String title, BigDecimal amount, LocalDate dueDate) {
		jdbc.sql("""
				insert into payment (id, wedding_id, title, amount, due_date)
				values (:id, :wedding, :title, :amount, :due)
				""")
				.param("id", UUID.randomUUID()).param("wedding", weddingId).param("title", title.trim())
				.param("amount", amount).param("due", dueDate).update();
	}

	public void setReceived(UUID weddingId, UUID paymentId, boolean received) {
		mustChangeOne(jdbc.sql("""
				update payment set received_on = case when :received then coalesce(received_on, :today) end
				where id = :id and wedding_id = :wedding
				""")
				.param("received", received).param("today", portal.today()).param("id", paymentId)
				.param("wedding", weddingId).update());
	}

	public void delete(UUID weddingId, UUID paymentId) {
		mustChangeOne(jdbc.sql("delete from payment where id = :id and wedding_id = :wedding")
				.param("id", paymentId).param("wedding", weddingId).update());
	}

	private static void mustChangeOne(int rows) {
		if (rows != 1) {
			throw new NotFoundException();
		}
	}
}
