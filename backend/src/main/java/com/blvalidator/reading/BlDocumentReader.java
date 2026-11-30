package com.blvalidator.reading;

import java.util.List;

public interface BlDocumentReader {

    ReadValue readBlNumber(byte[] pdf);

    List<FieldReading> readFields(byte[] pdf, List<RequestedField> fields);
}
