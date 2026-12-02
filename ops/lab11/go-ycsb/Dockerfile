# Builds go-ycsb in a container; the host has no Go. The book pins golang:1.23, the mirror has 1.26.
FROM golang:1.26
ARG YCSB_REF=master
RUN git clone --depth 1 --branch ${YCSB_REF} https://github.com/pingcap/go-ycsb /go-ycsb
WORKDIR /go-ycsb
RUN go build -o /go-ycsb/bin/go-ycsb ./cmd/go-ycsb
ENTRYPOINT ["/go-ycsb/bin/go-ycsb"]
