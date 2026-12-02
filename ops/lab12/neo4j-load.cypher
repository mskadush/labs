CREATE CONSTRAINT user_id IF NOT EXISTS FOR (u:User) REQUIRE u.id IS UNIQUE;
LOAD CSV WITH HEADERS FROM 'file:///users.csv' AS row
CALL { WITH row CREATE (:User {id: toInteger(row.id)}) } IN TRANSACTIONS OF 50000 ROWS;
LOAD CSV WITH HEADERS FROM 'file:///follows.csv' AS row
CALL {
  WITH row
  MATCH (a:User {id: toInteger(row.follower_id)}), (b:User {id: toInteger(row.followee_id)})
  CREATE (a)-[:FOLLOWS]->(b)
} IN TRANSACTIONS OF 50000 ROWS;
