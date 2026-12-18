package com.fintech.transactionservice.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Beneficiary {

    @Column(name = "beneficiary_account_number", length = 34)
    private String accountNumber;

    @Column(name = "beneficiary_name", length = 100)
    private String name;

    @Column(name = "beneficiary_country", length = 2)
    private String country;
}