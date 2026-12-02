// Turns the imported CSV strings into dates and the explicit `open` flag, then builds the indexes.
db.disputes.updateMany({}, [{ $set: { open: { $ne: ["$status", "CLOSED"] },
  created_at: { $toDate: "$created_at" }, updated_at: { $toDate: "$updated_at" } } }]);
db.disputes.createIndex({ id: 1 }, { unique: true, name: "id_unique" });
db.disputes.createIndex({ consumer_id: 1, transaction_id: 1 },
  { unique: true, partialFilterExpression: { open: true }, name: "one_open_dispute" });
