package com.pafoid.skate.cli

internal fun CliCommand.requiredOperation(): OperationCall = checkNotNull(operationCall()) { "$this runs no operation" }
